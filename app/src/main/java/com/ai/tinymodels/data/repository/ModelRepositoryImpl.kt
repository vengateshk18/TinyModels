package com.ai.tinymodels.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.core.database.DownloadedModelDao
import com.ai.tinymodels.core.database.ModelFileDao
import com.ai.tinymodels.core.database.entities.DownloadedModelEntity
import com.ai.tinymodels.core.database.entities.ModelFileEntity
import com.ai.tinymodels.core.network.HttpException
import com.ai.tinymodels.core.network.HuggingFaceApi
import com.ai.tinymodels.core.network.NetworkErrorMapper
import com.ai.tinymodels.core.network.dto.ModelCollectionDtoParser
import com.ai.tinymodels.core.network.dto.ModelDtoParser
import com.ai.tinymodels.data.collections.CollectionCatalog
import com.ai.tinymodels.data.collections.CollectionRateLimit
import com.ai.tinymodels.data.collections.ModelDetailsMemory
import com.ai.tinymodels.data.collections.CollectionVerificationCache
import com.ai.tinymodels.data.collections.CollectionVerifier
import dagger.hilt.android.qualifiers.ApplicationContext
import com.ai.tinymodels.domain.model.CatalogPage
import com.ai.tinymodels.domain.model.CollectionsPage
import com.ai.tinymodels.domain.model.ModelCollection
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.usecase.model.ModelStorageGate
import com.ai.tinymodels.domain.model.MobileFit
import com.ai.tinymodels.domain.model.ModelCollectionDetail
import com.ai.tinymodels.domain.model.ModelDetails
import com.ai.tinymodels.domain.model.ModelFilePolicy
import com.ai.tinymodels.domain.model.ModelFilter
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.model.ModelSummary
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.CollectionFeedSupport
import com.ai.tinymodels.domain.repository.CollectionPrefillBudget
import com.ai.tinymodels.domain.model.ModelKindPolicy
import kotlinx.coroutines.NonCancellable
import java.nio.file.StandardCopyOption
import com.ai.tinymodels.domain.usecase.model.DownloadPaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.nio.file.Files
import javax.inject.Inject
import javax.inject.Singleton

/** Room + HuggingFace-backed implementation of [ModelRepository]. */
@Singleton
class ModelRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadedModelDao: DownloadedModelDao,
    private val modelFileDao: ModelFileDao,
    private val api: HuggingFaceApi,
    private val dispatchers: DispatcherProvider
) : ModelRepository, CollectionFeedSupport {

    private val collectionRateLimit = CollectionRateLimit.Shared
    override val collectionPauseSeconds = collectionRateLimit.pauseSeconds
    private val detailsMemory = ModelDetailsMemory()
    private val detailsPermits = Semaphore(6)

    private val catalogCache = CatalogCache()

    // ---- Remote catalog ----

    override suspend fun listModels(
        search: String?,
        filter: ModelFilter,
        feed: com.ai.tinymodels.domain.model.ModelFeed,
        tag: String?,
        limit: Int
    ): AppResult<CatalogPage> =
        withContext(dispatchers.io) {
            val query = search?.trim().orEmpty()
            val normalizedTag = tag?.trim()?.takeIf { it.isNotBlank() }
            val cacheKey = "${filter.name}|${feed.name}|${normalizedTag.orEmpty()}|${query.lowercase()}|$limit"
            catalogCache.get(cacheKey)?.let { return@withContext AppResult.Success(it) }

            AppResult.runCatching(errorMapper = NetworkErrorMapper::toAppError) {
                val branches = branchesFor(query, filter)

                // Branches run in parallel; one flaky branch is skipped rather
                // than failing the whole catalog.
                val outcomes = coroutineScope {
                    branches.map { branch ->
                        async { runCatchingNonCancellable { fetchBranch(branch, limit, feed.sort, normalizedTag) } }
                    }.awaitAll()
                }
                val successes = outcomes.mapNotNull { it.getOrNull() }
                if (successes.isEmpty()) {
                    throw outcomes.first().exceptionOrNull()
                        ?: IllegalStateException("Model catalog unavailable")
                }

                val merged = LinkedHashMap<String, ModelSummary>()
                successes.flatMap { it.models }.forEach { merged.putIfAbsent(it.modelId, it) }

                val sorted = when (feed) {
                    com.ai.tinymodels.domain.model.ModelFeed.TRENDING ->
                        merged.values
                            .filter { it.hasRuntimeFiles }
                            .filter { model -> filter.format?.let(model::hasFormat) ?: true }
                            .filter { !MobileFit.isTooLargeForMobile(it) }
                            .sortedWith(
                                compareByDescending<ModelSummary> { MobileFit.isMobileFriendly(it) }
                                    .thenByDescending { it.trendingScore ?: 0.0 }
                                    .thenByDescending { it.downloads ?: 0L }
                            )
                    com.ai.tinymodels.domain.model.ModelFeed.NEW ->
                        merged.values
                            .filter { it.hasRuntimeFiles }
                            .filter { model -> filter.format?.let(model::hasFormat) ?: true }
                            .filter { !MobileFit.isTooLargeForMobile(it) }
                            .sortedWith(
                                compareByDescending<ModelSummary> { MobileFit.isMobileFriendly(it) }
                                    .thenByDescending { it.createdAt.orEmpty() }
                                    .thenByDescending { it.downloads ?: 0L }
                            )
                    com.ai.tinymodels.domain.model.ModelFeed.UPDATED ->
                        merged.values
                            .filter { it.hasRuntimeFiles }
                            .filter { model -> filter.format?.let(model::hasFormat) ?: true }
                            .filter { !MobileFit.isTooLargeForMobile(it) }
                            .sortedWith(
                                compareByDescending<ModelSummary> { MobileFit.isMobileFriendly(it) }
                                    .thenByDescending { it.lastModified.orEmpty() }
                                    .thenByDescending { it.downloads ?: 0L }
                            )
                    else ->
                        merged.values
                            .filter { it.hasRuntimeFiles }
                            .filter { model -> filter.format?.let(model::hasFormat) ?: true }
                            .filter { !MobileFit.isTooLargeForMobile(it) }
                            .sortedWith(
                                compareByDescending<ModelSummary> { MobileFit.isMobileFriendly(it) }
                                    .thenByDescending { it.downloads ?: 0L }
                            )
                }

                val page = CatalogPage(
                    models = sorted,
                    hasMore = successes.any { it.hitLimit }
                )
                catalogCache.put(cacheKey, page)
                page
            }
        }

    override suspend fun getModelTagTypes(): AppResult<Map<String, List<String>>> =
        withContext(dispatchers.io) {
            AppResult.runCatching(errorMapper = NetworkErrorMapper::toAppError) {
                val json = api.getModelTagsByType()
                val root = org.json.JSONObject(json)
                val result = linkedMapOf<String, List<String>>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val arr = root.optJSONArray(key) ?: continue
                    val values = buildList {
                        for (i in 0 until arr.length()) {
                            val item = arr.opt(i)
                            val label = when (item) {
                                is String -> item
                                is org.json.JSONObject -> item.optString("id").ifBlank { item.optString("label") }
                                else -> item?.toString().orEmpty()
                            }
                            if (label.isNotBlank()) add(label)
                        }
                    }
                    if (values.isNotEmpty()) result[key] = values.distinct()
                }
                result
            }
        }

    override suspend fun getModelFileSizes(modelId: String): AppResult<Map<String, Long>> =
        withContext(dispatchers.io) {
            AppResult.runCatching(errorMapper = NetworkErrorMapper::toAppError) {
                val json = api.getModelTree(modelId)
                val array = org.json.JSONArray(json)
                buildMap {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val path = obj.optString("path").ifBlank { obj.optString("rfilename") }
                        if (path.isBlank()) continue
                        val type = obj.optString("type")
                        if (type.isNotBlank() && type != "file" && type != "blob") continue
                        val lfsSize = obj.optJSONObject("lfs")?.optLong("size", 0L) ?: 0L
                        val size = when {
                            lfsSize > 0L -> lfsSize
                            obj.optLong("size", 0L) > 0L -> obj.optLong("size", 0L)
                            else -> 0L
                        }
                        if (size > 0L) put(path, size)
                    }
                }
            }
        }

    /** One API query feeding the catalog — a search keyword or an author feed. */
    private data class CatalogBranch(val search: String? = null, val author: String? = null)

    /** Result of one branch query, before merging and filtering. */
    private data class BranchFetch(val models: List<ModelSummary>, val hitLimit: Boolean)

    /**
     * The HF hub has no single "mobile chat models" feed, so browse merges
     * several branches (mirroring how models are found on the web):
     *  - `search=litertlm` — community LiteRT-LM uploads,
     *  - `author=litert-community` — the main publisher of `.litertlm`,
     *  - `search=gguf` — quantized models for llama.cpp-style runtimes.
     * Format chips narrow this down to their own keyword; a typed query
     * replaces the branches entirely.
     */
    private fun branchesFor(query: String, filter: ModelFilter): List<CatalogBranch> {
        if (query.isNotBlank()) return listOf(CatalogBranch(search = query))
        return when (filter.format) {
            null -> listOf(
                CatalogBranch(search = "litertlm"),
                LITERT_COMMUNITY_BRANCH,
                CatalogBranch(search = "gguf")
            )
            ModelFormat.GGUF -> listOf(CatalogBranch(search = "gguf"))
            ModelFormat.LITERTLM -> listOf(CatalogBranch(search = "litertlm"), LITERT_COMMUNITY_BRANCH)
            ModelFormat.TASK -> listOf(CatalogBranch(search = "mediapipe"), LITERT_COMMUNITY_BRANCH)
            ModelFormat.TFLITE -> listOf(CatalogBranch(search = "tflite"), LITERT_COMMUNITY_BRANCH)
        }
    }

    private fun fetchBranch(
        branch: CatalogBranch,
        limit: Int,
        sort: String,
        tag: String?
    ): BranchFetch {
        val expand = listOf(
            "author", "downloads", "likes", "lastModified", "createdAt", "trendingScore",
            "tags", "pipeline_tag", "library_name", "siblings", "gated", "cardData"
        )
        val json = api.listModels(
            search = branch.search,
            pipelineTag = CATALOG_PIPELINE_TAG,
            author = branch.author,
            limit = limit,
            sort = sort,
            expand = expand,
            tagFilter = tag
        )
        val models = ModelDtoParser.parseModelList(json)
        return BranchFetch(models = models, hitLimit = models.size >= limit)
    }

    override suspend fun getModelDetails(modelId: String): AppResult<ModelDetails> =
        withContext(dispatchers.io) {
            AppResult.runCatching(
                errorMapper = NetworkErrorMapper::toAppError
            ) {
                sharedModelDetails(modelId)
            }
        }

    private suspend fun sharedModelDetails(modelId: String): ModelDetails = detailsMemory.getOrLoad(modelId) {
        detailsPermits.withPermit {
            collectionRateLimit.request {
                ModelDtoParser.parseDetails(api.getModelDetails(modelId, MODEL_DETAILS_EXPAND))
            }
        }
    }

    override suspend fun getBrowseCollections(): AppResult<List<com.ai.tinymodels.domain.model.ModelCollection>> =
        withContext(dispatchers.io) {
            AppResult.runCatching(errorMapper = NetworkErrorMapper::toAppError) {
                val owners = listOf("google", "LiquidAI", "litert-community")
                val collections = coroutineScope {
                    owners.map { owner ->
                        async {
                            runCatchingNonCancellable {
                                ModelCollectionDtoParser.parseCollections(api.listCollections(owner = owner, limit = 8))
                            }.getOrDefault(emptyList())
                        }
                    }.awaitAll().flatten()
                }
                collections
                    .filter { it.modelIds.isNotEmpty() }
                    .distinctBy { it.slug }
                    .sortedByDescending { it.itemCount }
                    .take(12)
            }
        }

    override suspend fun getCollectionsPage(page: Int): AppResult<CollectionsPage> =
        withContext(dispatchers.io) {
            AppResult.runCatching(errorMapper = NetworkErrorMapper::toAppError) {
                val owners = CollectionCatalog.owners(page)
                // Publishers load in parallel; one that fails is skipped rather than failing the page.
                val outcomes = coroutineScope {
                    owners.map { owner ->
                        async {
                            runCatchingNonCancellable {
                                collectionRateLimit.request {
                                    ModelCollectionDtoParser.parseCollections(
                                        api.listCollections(
                                            owner = owner,
                                            limit = CollectionCatalog.COLLECTIONS_PER_OWNER,
                                            sort = COLLECTIONS_SORT
                                        )
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
                // An incomplete prefill page is not a completed page. Leave the same
                // page index in the feed so explicit Load more replays it without the budget.
                outcomes.firstNotNullOfOrNull { it.exceptionOrNull() as? CollectionPrefillBudget.LimitReached }
                    ?.let { throw it }
                val failure = outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }
                if (failure != null && outcomes.all { it.isFailure }) throw failure
                CollectionsPage(
                    collections = outcomes.flatMap { it.getOrDefault(emptyList()) }.distinctBy { it.slug },
                    hasMore = CollectionCatalog.hasMore(page),
                    checkedPublishers = outcomes.count { it.isSuccess },
                )
            }
        }

    private val collectionCache by lazy {
        CollectionVerificationCache(File(context.cacheDir, COLLECTION_CHECKS_FILE), System::currentTimeMillis)
    }

    private suspend fun fetchCollection(slug: String): ModelCollection = collectionRateLimit.request {
        ModelCollectionDtoParser.parseCollection(api.getCollection(slug))
    }

    private val collectionVerifier by lazy {
        CollectionVerifier(
            cache = collectionCache,
            loadModelIds = { slug -> fetchCollection(slug).modelIds },
            isEligible = { modelId -> collectionModel(modelId) != null },
            persistImmediately = false,
        )
    }

    override suspend fun flushCollectionChecks() = withContext(dispatchers.io) { collectionCache.flush() }

    override suspend fun verifyCollection(collection: ModelCollection): Boolean? =
        withContext(dispatchers.io) { collectionVerifier.verify(collection) }

    override suspend fun getCollectionModels(slug: String): AppResult<ModelCollectionDetail> =
        withContext(dispatchers.io) {
            AppResult.runCatching(errorMapper = NetworkErrorMapper::toAppError) {
                val collection = fetchCollection(slug)
                val outcomes = coroutineScope {
                    collection.modelIds.take(CollectionVerifier.MODELS_CHECKED).map { id ->
                        async { runCatchingNonCancellable { collectionModel(id) } }
                    }.awaitAll()
                }
                val models = outcomes.mapNotNull { it.getOrNull() }
                // A network failure must not read as "nothing runs here": the Collections
                // screen only lists collections that have a model, so ask for a retry instead.
                if (models.isEmpty()) {
                    outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
                }
                ModelCollectionDetail(
                    collection = collection.copy(itemCount = models.size),
                    models = models
                )
            }
        }

    /**
     * The one rule for a collection's models, shared by [getCollectionModels] and
     * [verifyCollection]: the model has a file TinyModels can run and fits on a phone.
     * Null when it doesn't or can no longer be opened; throws when the network failed.
     */
    private suspend fun collectionModel(modelId: String): ModelSummary? {
        val details = try {
            sharedModelDetails(modelId)
        } catch (unavailable: HttpException) {
            if (unavailable.code in UNAVAILABLE_MODEL_CODES) return null
            throw unavailable
        }
        val compatible = details.allRunnableFiles.filter { ModelKindPolicy.isChatFile(details, it) }
        if (compatible.isEmpty()) return null
        return details.toSummary().copy(siblings = compatible).takeUnless(MobileFit::isTooLargeForMobile)
    }

    private fun ModelDetails.toSummary(): ModelSummary = ModelSummary(
        id = id,
        modelId = id,
        author = author.orEmpty(),
        likes = likes,
        downloads = downloads,
        tags = tags,
        libraryName = libraryName,
        pipelineTag = pipelineTag,
        lastModified = lastModified,
        siblings = siblings,
        createdAt = createdAt,
        trendingScore = trendingScore,
        license = license,
        contextLength = contextLength
    )

    /** Like [Result.runCatching] but lets coroutine cancellation abort the fetch. */
    private suspend fun <T> runCatchingNonCancellable(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Throwable) {
        Result.failure(throwable)
    }

    // ---- Local downloads ----

    override fun observeDownloadedModels(): Flow<List<DownloadedModel>> =
        downloadedModelDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getDownloadedModel(modelId: String): DownloadedModel? =
        withContext(dispatchers.io) { downloadedModelDao.getById(modelId)?.toDomain() }

    override suspend fun deleteDownloadedModel(modelId: String) =
        withContext(dispatchers.io) {
            downloadedModelDao.getById(modelId)?.let { File(it.localPath).deleteRecursively() }
            modelFileDao.deleteAllForModel(modelId)
            downloadedModelDao.delete(modelId)
        }

    // ---- Local downloads (per-file children) ----

    override fun observeModelFiles(modelId: String): Flow<List<DownloadedModelFile>> =
        modelFileDao.observeByModelId(modelId).map { entities -> entities.map { it.toDomain() } }

    override fun observeDownloadedFiles(): Flow<List<DownloadedModelFile>> =
        modelFileDao.observeDownloaded().map { entities -> entities.map { it.toDomain() } }

    override fun observePausedFiles(): Flow<List<DownloadedModelFile>> =
        modelFileDao.observePaused().map { entities -> entities.map { it.toDomain() } }

    override fun observeUnfinishedFiles(): Flow<List<DownloadedModelFile>> =
        modelFileDao.observeUnfinished().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getModelFile(modelId: String, fileName: String): DownloadedModelFile? =
        withContext(dispatchers.io) { modelFileDao.getByModelIdAndFile(modelId, fileName)?.toDomain() }

    override suspend fun getDownloadedFileForModel(modelId: String): DownloadedModelFile? =
        withContext(dispatchers.io) {
            modelFileDao.getFirstDownloadedForModel(modelId)?.toDomain()
        }

    override suspend fun getLastDownloadedModel(): DownloadedModel? =
        withContext(dispatchers.io) {
            downloadedModelDao.getLastDownloaded()?.toDomain()
        }

    override suspend fun preRegisterModel(model: ModelDetails) =
        withContext(dispatchers.io) {
            // Only pre-register file tracking rows — do NOT insert into downloaded_models yet.
            // A DownloadedModelEntity is only inserted by the worker after a successful download.
            // This prevents the model from appearing in the "downloaded" list prematurely.
            model.allRunnableFiles.forEach { fileName ->
                val existing = modelFileDao.getByModelIdAndFile(model.id, fileName)
                if (existing == null) {
                    val format = ModelFormat.fromFileName(fileName)
                    modelFileDao.insert(
                        ModelFileEntity(
                            modelId = model.id,
                            fileName = fileName,
                            status = FileDownloadStatus.NOT_DOWNLOADED.name,
                            sizeBytes = 0L,
                            localPath = null,
                            error = null,
                            format = format
                        )
                    )
                }
            }
        }

    override suspend fun updateFileStatus(
        modelId: String,
        fileName: String,
        status: FileDownloadStatus,
        sizeBytes: Long?,
        localPath: String?,
        error: String?
    ) = withContext(dispatchers.io) {
        val updated = modelFileDao.updateStatus(modelId, fileName, status.name, sizeBytes, localPath, error)
        if (updated == 0) {
            // The tracking row is gone — e.g. a discarding cleanup removed it
            // while the screen was open. Re-create it, or the row has nothing
            // to attach live progress to and downloads look stuck.
            modelFileDao.insert(
                ModelFileEntity(
                    modelId = modelId,
                    fileName = fileName,
                    status = status.name,
                    sizeBytes = sizeBytes ?: 0L,
                    localPath = localPath,
                    error = error
                )
            )
        }
    }

    override suspend fun deleteModelFile(modelId: String, fileName: String) =
        withContext(dispatchers.io) { modelFileDao.delete(modelId, fileName) }

    // ---- Mapping ----

    private fun DownloadedModelEntity.toDomain() = DownloadedModel(
        modelId = modelId,
        author = author,
        libraryName = libraryName,
        pipelineTag = pipelineTag,
        localPath = localPath,
        downloadedAt = downloadedAt
    )

    private fun ModelFileEntity.toDomain() = DownloadedModelFile(
        modelId = modelId,
        fileName = fileName,
        status = runCatching { FileDownloadStatus.valueOf(status) }
            .getOrDefault(FileDownloadStatus.NOT_DOWNLOADED),
        sizeBytes = sizeBytes,
        localPath = localPath,
        error = error,
        isImported = isImported,
        format = format
    )

    // ---- Export / Import ----

    override suspend fun exportModelFile(
        modelId: String,
        fileName: String,
        destinationUri: Uri
    ): AppResult<Uri> =
        withContext(dispatchers.io) {
            AppResult.runCatching(
                errorMapper = { e -> AppError.Unknown(e.message, e) }
            ) {
                val baseName = fileName.substringAfterLast("/")
                val sourceFile = File(
                    context.filesDir,
                    "${TinyConstants.MODEL_DOWNLOAD_PATH_PREFIX}${modelId.replace("/", "_")}/$baseName"
                )
                if (!sourceFile.exists()) {
                    throw IllegalStateException(context.getString(R.string.model_import_file_not_found, baseName))
                }

                val resolver = context.contentResolver
                // Parent = the user-picked folder (tree URI from OpenDocumentTree).
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                    destinationUri,
                    DocumentsContract.getTreeDocumentId(destinationUri)
                )
                val destUri = DocumentsContract.createDocument(
                    resolver, parentDocUri, TinyConstants.MIME_TYPE_OCTET_STREAM, baseName
                ) ?: throw IllegalStateException(context.getString(R.string.model_import_create_failed, baseName))
                resolver.openOutputStream(destUri)?.use { output ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException(context.getString(R.string.model_import_write_failed, baseName))

                destUri
            }
        }

    override suspend fun importModel(
        sourceUri: Uri,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit
    ): AppResult<DownloadedModel> =
        ModelStorageGate.transfer(null) { copyAndRegisterModel(sourceUri, onProgress) }

    private suspend fun copyAndRegisterModel(
        sourceUri: Uri,
        onProgress: (Long, Long) -> Unit
    ): AppResult<DownloadedModel> =
        withContext(dispatchers.io) {
            AppResult.runCatching(
                errorMapper = { e -> AppError.Unknown(e.message, e) }
            ) {
                val fileName = getFileNameFromUri(sourceUri)
                    ?: throw IllegalStateException(context.getString(R.string.model_import_no_file_name))

                // `.task` (MediaPipe) and `.tflite` have no runtime in this
                // build. Reject them with an explanation instead of storing a
                // file that can never load.
                if (ModelFilePolicy.isKnownUnsupported(fileName)) {
                    throw IllegalArgumentException(
                        context.getString(R.string.model_import_unsupported_format)
                    )
                }

                if (!fileName.isModelFile()) {
                    throw IllegalArgumentException(
                        context.getString(R.string.model_import_invalid_file_type)
                    )
                }
                // A projector alone is not runnable. It is fetched automatically
                // alongside its main GGUF model, so importing one standalone
                // would only create an unloadable entry in the library.
                if (fileName.isVisionProjectorFile()) {
                    throw IllegalArgumentException(
                        context.getString(R.string.model_import_projector_not_model)
                    )
                }
                val format = ModelFormat.fromFileName(fileName)

                // Extract modelId from filename (remove extension)
                val modelId = fileName.modelFileDisplayName().replace("_", "/")

                // Check if already exists
                val existingModel = downloadedModelDao.getById(modelId)
                val existingFiles = modelFileDao.getByModelId(modelId).map { it.fileName }.toSet()

                if (existingModel != null && existingFiles.contains(fileName)) {
                    throw IllegalStateException(context.getString(R.string.model_import_already_exists))
                }

                // Copy to internal storage
                val modelDir = File(context.filesDir, "${TinyConstants.MODEL_DIRECTORY_NAME}/${modelId.replace("/", "_")}")
                modelDir.mkdirs()
                val targetFile = File(modelDir, fileName)
                // A file no model or download knows is left over from an import that was interrupted. It is
                // replaced, but only once the new copy is complete.
                suspend fun belongsToAModel() = targetFile.exists() && modelFileDao.getAll().any {
                    DownloadPaths.finalFile(context.filesDir, it.modelId, it.fileName) == targetFile
                }
                if (targetFile.parentFile != modelDir || belongsToAModel()) {
                    throw IllegalStateException(context.getString(R.string.model_import_already_exists))
                }

                val totalBytes = runCatching {
                    context.contentResolver.openAssetFileDescriptor(sourceUri, "r")?.use { afd ->
                        if (afd.length >= 0) afd.length else -1L
                    } ?: -1L
                }.getOrDefault(-1L)

                val staged = File.createTempFile("import-", ".part", modelDir)
                try {
                    context.contentResolver.openInputStream(sourceUri)?.use { input ->
                        staged.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var copied = 0L
                            onProgress(0L, totalBytes)
                            while (true) {
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                copied += read
                                onProgress(copied, totalBytes)
                            }
                        }
                    } ?: throw IllegalStateException(context.getString(R.string.model_import_open_failed))
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                } catch (failure: Throwable) {
                    staged.delete()
                    // Only goes when nothing else is in it.
                    modelDir.delete()
                    throw failure
                }

                // From here on it finishes even if the user leaves: a file without its row cannot be used.
                withContext(NonCancellable) {
                    try {
                        ModelStorageGate.publish {
                            if (belongsToAModel()) throw IllegalStateException(context.getString(R.string.model_import_already_exists))
                            Files.move(staged.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                    } finally {
                        staged.delete()
                    }

                    val fileSize = targetFile.length()
                    val now = System.currentTimeMillis()

                    // Insert or get parent model
                    val libraryName = when (format) {
                        ModelFormat.TASK -> "mediapipe"
                        ModelFormat.TFLITE -> "tensorflow-lite"
                        ModelFormat.GGUF -> "llama.cpp"
                        else -> "litertlm"
                    }
                    val pipelineTag = "text-generation"
                    val modelEntity = downloadedModelDao.getById(modelId) ?: DownloadedModelEntity(
                        modelId = modelId,
                        author = "imported",
                        libraryName = libraryName,
                        pipelineTag = pipelineTag,
                        localPath = modelDir.absolutePath,
                        downloadedAt = now
                    ).also { downloadedModelDao.insertIfAbsent(it) }

                    // Insert file record with isImported = true
                    modelFileDao.insert(
                        ModelFileEntity(
                            modelId = modelId,
                            fileName = fileName,
                            status = FileDownloadStatus.DOWNLOADED.name,
                            sizeBytes = fileSize,
                            localPath = modelDir.absolutePath,
                            error = null,
                            isImported = true,
                            format = format
                        )
                    )

                    existingModel?.toDomain() ?: modelEntity.toDomain()
                }
            }
        }

    /**
     * Extracts file name from a content URI.
     */
    private fun getFileNameFromUri(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME))
                } else {
                    // Fallback: try last path segment
                    uri.lastPathSegment?.takeIf { it.isModelFile() }
                }
            }
        } catch (e: Exception) {
            uri.lastPathSegment?.takeIf { it.isModelFile() }
        }
    }

    /**
     * Checks if a filename has a supported model file extension.
     */
    private fun String.isModelFile(): Boolean {
        return this.endsWith(".litertlm", ignoreCase = true) ||
            this.endsWith(".task", ignoreCase = true) ||
            this.endsWith(".tflite", ignoreCase = true) ||
            this.endsWith(".gguf", ignoreCase = true)
    }

    private companion object {
        /** Every catalog branch is limited to chat models — this is a chat app. */
        const val CATALOG_PIPELINE_TAG = "text-generation"

        /** The main publisher of ready-to-run LiteRT-LM files. */
        val LITERT_COMMUNITY_BRANCH = CatalogBranch(author = "litert-community")

        /** Each publisher's liveliest collections first. */
        const val COLLECTIONS_SORT = "trending"

        /** Collection check results, kept in the cache dir so the OS may clear them. */
        const val COLLECTION_CHECKS_FILE = "collections/checked-v2.json"

        val MODEL_DETAILS_EXPAND = listOf(
            "downloads", "likes", "lastModified", "createdAt", "trendingScore",
            "tags", "pipeline_tag", "library_name", "siblings", "gated",
            "cardData", "config", "gguf", "safetensors", "widgetData", "sha", "usedStorage"
        )

        /** A removed, private or disabled repository: it can't be opened, so it doesn't count. */
        val UNAVAILABLE_MODEL_CODES = setOf(401, 403, 404, 410)
    }
}
