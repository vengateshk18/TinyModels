package com.ai.tinymodels.data.imagegen

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.core.database.ImageModelDao
import com.ai.tinymodels.core.database.entities.ImageModelEntity
import com.ai.tinymodels.core.imagegen.DiffusionGgufProbe
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.requiredFreeBytes
import com.ai.tinymodels.core.imagegen.verifyFiles
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

data class ImageModelDownload(val manifest: ImageModelManifest, val status: ImageModelDownloadStatus, val licenseId: String)

@Singleton
class ImageModelRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ImageModelDao,
    private val settings: SettingsRepository,
    private val hubDao: com.ai.tinymodels.core.database.HubImageManifestDao? = null,
) {
    private val store = ImageModelPackageStore(File(context.filesDir, "image-models")) {
        context.filesDir.usableSpace
    }
    private val scheduling = Mutex()
    private val hubRestoreLock = Mutex()
    @Volatile private var checkedHubRestore = false

    /** The database shares its Android backup domain with chats; weights and this marker do not. */
    private suspend fun checkHubRestore() {
        if (checkedHubRestore || hubDao == null) return
        hubRestoreLock.withLock {
            if (checkedHubRestore) return@withLock
            withContext(Dispatchers.IO) {
                val marker = File(context.noBackupFilesDir, "community-image-weights-v1")
                if (!marker.isFile) {
                    // Only rows without private weights may have come from OS backup.
                    // A legitimate install whose marker was lost must not orphan its files.
                    hubDao.all().filterNot { row ->
                        runCatching {
                            val manifest = row.verifiedManifest()
                            store.filesReady(manifest) || store.partialDownloadBytes(manifest) > 0L
                        }.getOrDefault(false)
                    }.forEach { row ->
                        dao.delete(row.id)
                        hubDao.delete(row.id)
                    }
                    marker.createNewFile()
                }
                checkedHubRestore = true
            }
        }
    }
    private val downloadMutations = Mutex()
    private val statusRefresh = MutableStateFlow(0L)
    private val preferences by lazy { context.getSharedPreferences("image_model_download_state", Context.MODE_PRIVATE) }
    private val manager get() = WorkManager.getInstance(context)
    private val transport by lazy { ImageModelDownloadTransport() }

    fun observeModels(): Flow<List<ImageModel>> = dao.observeAll().map { rows ->
        rows.mapNotNull { row ->
            val manifest = resolveManifest(row.id) ?: return@mapNotNull null
            ImageModel(manifest, row.addedAtMillis, row.isImported).takeIf { store.filesReady(manifest) }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun resolveManifest(id: String): ImageModelManifest? {
        ImageModelCatalog.find(id)?.let { return it }
        if (!id.startsWith("hub:")) return null
        checkHubRestore()
        return hubDao?.get(id)?.let { runCatching { it.verifiedManifest() }.getOrNull() }
    }

    suspend fun resolveHubLicense(id: String): Pair<String, String>? {
        checkHubRestore()
        return hubDao?.get(id)?.takeIf { runCatching { it.verifiedManifest() }.isSuccess }
            ?.let { it.acceptanceId to it.licenseText }
    }

    suspend fun registerHubManifest(entity: com.ai.tinymodels.core.database.entities.HubImageManifestEntity): String = io {
        if (!com.ai.tinymodels.BuildConfig.IMAGE_HUB_BROWSE) transferError(ImageModelTransferIssue.UNAVAILABLE)
        checkHubRestore()
        val database = hubDao ?: transferError(ImageModelTransferIssue.UNAVAILABLE)
        entity.verifiedManifest()
        scheduling.withLock {
            val prior = database.get(entity.id)
            // A running download remains tied to precisely the terms accepted when queued.
            if (prior != null && prior.copy(addedAt = entity.addedAt) != entity) {
                transferError(ImageModelTransferIssue.INVALID_FILE)
            }
            database.put(prior ?: entity)
            refreshStatus()
        }
        entity.acceptanceId
    }

    suspend fun importFrom(uri: Uri, onProgress: (Long, Long) -> Unit = { _, _ -> }): ImageModel =
        importIfRecognized(uri, true, onProgress) ?: transferError(ImageModelTransferIssue.INVALID_FILE)

    /** Null means an ordinary model; a recognized but damaged image must never fall back to chat. */
    suspend fun importIfRecognized(
        uri: Uri,
        imageStudioEnabled: Boolean,
        onProgress: (Long, Long) -> Unit,
    ): ImageModel? = io {
        val resolver = context.contentResolver
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) transferError(ImageModelTransferIssue.INVALID_FILE)
        val (name, cursorSize) = resolver.imageSourceMetadata(uri)
        val size = cursorSize ?: resolver.imageSourceLength(uri)
        checkHubRestore()
        val hubCandidates = hubDao?.all().orEmpty().filter { size == null || it.size == size }
            .mapNotNull { runCatching { it.verifiedManifest() }.getOrNull() }
        val hubMatch = if (hubCandidates.isNotEmpty()) {
            resolver.openModelSource(uri).use { it.findExactImageFile(hubCandidates) }
        } else null
        val named = ImageModelCatalog.withImportName(name)
        val manifest = if (hubMatch != null) {
            hubMatch
        } else if (named != null) {
            ImageModelCatalog.forImport(name, size) ?: transferError(ImageModelTransferIssue.INVALID_FILE)
        } else {
            val sized = ImageModelCatalog.forGgufImportSize(size)
            // Explicit chat containers need no speculative reads unless they share the size
            // of a pinned image checkpoint (for example a renamed file).
            if (sized == null && name.endsWith(".litertlm", ignoreCase = true)) return@io null
            val coroutine = currentCoroutineContext()
            val kind = resolver.openModelSource(uri).use { input ->
                DiffusionGgufProbe.sniff(input) { coroutine.ensureActive() }
            }
            when (kind) {
                DiffusionGgufProbe.Kind.NOT_GGUF -> return@io null
                DiffusionGgufProbe.Kind.CHAT_GGUF, DiffusionGgufProbe.Kind.AMBIGUOUS_GGUF -> {
                    // Do not misroute a chat file just because the length happens to match.
                    // Also handle checked image files whose format metadata is uninformative.
                    val candidate = sized ?: return@io null
                    if (resolver.openModelSource(uri).use { it.findExactImageFile(listOf(candidate)) } == null) {
                        return@io null
                    }
                    candidate
                }
                DiffusionGgufProbe.Kind.DIFFUSION_GGUF -> {
                    if (!imageStudioEnabled) transferError(ImageModelTransferIssue.UNAVAILABLE)
                    val detected = sized ?: if (size == null) {
                        resolver.openModelSource(uri).use { it.findExactImageFile(ImageModelCatalog.entries) }
                    } else {
                        null
                    }
                    detected ?: transferError(ImageModelTransferIssue.UNAVAILABLE)
                }
            }
        }
        if (!imageStudioEnabled) transferError(ImageModelTransferIssue.UNAVAILABLE)
        store.exclusive {
            checkDeviceFit(manifest)
            val total = manifest.files.single().sizeBytes
            onProgress(0, total)
            var lastUpdate = Long.MIN_VALUE / 2
            // Do not retain URI permissions or paths. Only the verified private copy survives.
            val installed = store.importSingle(
                manifest,
                source = { resolver.openModelSource(uri) },
                onProgress = { bytes ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUpdate >= 120L || bytes == total) {
                        lastUpdate = now
                        onProgress(bytes, total)
                    }
                },
            )
            recordInstall(manifest, installed, isImported = true)
        }
    }

    /** Moves only verified app-owned legacy downloads; never accepts a caller-supplied URI. */
    internal suspend fun recoverLegacyDownload(id: String, file: File): ImageModel = io {
        val root = File(context.filesDir, TinyConstants.MODEL_DIRECTORY_NAME).canonicalFile
        val canonical = file.canonicalFile
        if (!canonical.toPath().startsWith(root.toPath()) ||
            !java.nio.file.Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
        ) transferError(ImageModelTransferIssue.INVALID_FILE)
        val manifest = requireManifest(id)
        if (manifest.files.single().sizeBytes != canonical.length()) {
            transferError(ImageModelTransferIssue.INVALID_FILE)
        }
        store.exclusive {
            val installed = store.linkVerifiedLegacy(manifest, canonical)
            recordInstall(manifest, installed, isImported = true)
        }
    }

    private fun ContentResolver.imageSourceMetadata(uri: Uri): Pair<String, Long?> =
        optionalProviderMetadata {
            query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameColumn >= 0) cursor.getString(nameColumn).orEmpty() else ""
                    val bytes = if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) cursor.getLong(sizeColumn) else -1
                    name to bytes.takeIf { it > 0L }
                }
        } ?: ("" to null)

    private fun ContentResolver.imageSourceLength(uri: Uri): Long? = optionalProviderMetadata {
        openAssetFileDescriptor(uri, "r")?.use { descriptor ->
            descriptor.declaredLength.takeIf { it > 0L }
                ?: descriptor.parcelFileDescriptor.statSize.takeIf { descriptor.startOffset == 0L && it > 0L }
        }
    }

    private inline fun <T> optionalProviderMetadata(read: () -> T?): T? = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null // Providers may expose streams but not support a metadata column or a seekable descriptor.
    }

    private fun ContentResolver.openModelSource(uri: Uri): InputStream =
        openInputStream(uri) ?: transferError(ImageModelTransferIssue.IO)

    /** Size-less document streams are considered only after positive diffusion evidence. */
    private suspend fun InputStream.findExactImageFile(candidates: List<ImageModelManifest>): ImageModelManifest? {
        val ggufs = candidates.mapNotNull { model ->
            model.files.singleOrNull()?.takeIf { it.name.endsWith(".gguf", ignoreCase = true) }?.let { model to it }
        }
        val maxBytes = ggufs.maxOfOrNull { (_, file) -> file.sizeBytes } ?: return null
        val sha = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(128 * 1024)
        var readBytes = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            // One extra byte distinguishes an exact-size stream from an oversized one.
            val count = read(buffer, 0, minOf(buffer.size.toLong(), maxBytes - readBytes + 1).toInt())
            if (count < 0) break
            if (count == 0 || count > maxBytes - readBytes) return null
            readBytes += count
            sha.update(buffer, 0, count)
        }
        currentCoroutineContext().ensureActive()
        val digest = sha.digest().toHexString()
        return ggufs.firstOrNull { (_, file) ->
            file.sizeBytes == readBytes && digest.equals(file.sha256, true)
        }?.first
    }

    /**
     * The entire native operation, including engine.close(), must be inside this block.
     * Do not return the directory or use it after the lease ends.
     */
    suspend fun <T> withInstalledModel(id: String, block: suspend (ImageModelManifest, File) -> T): T =
        store.exclusive {
            val manifest = withContext(Dispatchers.IO) {
                requireManifest(id).also {
                    if (dao.get(id) == null || !store.filesReady(it)) {
                        transferError(ImageModelTransferIssue.UNAVAILABLE)
                    }
                }
            }
            block(manifest, store.directory(id))
        }

    /** Export only into a folder picked by the user; never overwrite an existing document. */
    suspend fun exportModel(id: String, destination: Uri): Uri = io {
        if (destination.scheme != ContentResolver.SCHEME_CONTENT || !DocumentsContract.isTreeUri(destination)) {
            transferError(ImageModelTransferIssue.IO)
        }
        store.exclusive {
            val manifest = requireManifest(id)
            if (dao.get(id) == null) transferError(ImageModelTransferIssue.UNAVAILABLE)
            val resolver = context.contentResolver
            val folder = DocumentsContract.buildDocumentUriUsingTree(
                destination, DocumentsContract.getTreeDocumentId(destination)
            )
            store.exportSingle(manifest) { modelFile, input ->
                val document = DocumentsContract.createDocument(
                    resolver, folder, TinyConstants.MIME_TYPE_OCTET_STREAM, modelFile.name
                ) ?: transferError(ImageModelTransferIssue.IO)
                try {
                    val output = resolver.openOutputStream(document, "w")
                        ?: transferError(ImageModelTransferIssue.IO)
                    output.use {
                        val buffer = ByteArray(128 * 1024)
                        var copied = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0 || count > modelFile.sizeBytes - copied) {
                                transferError(ImageModelTransferIssue.INVALID_FILE)
                            }
                            it.write(buffer, 0, count)
                            copied += count
                        }
                        if (copied != modelFile.sizeBytes) transferError(ImageModelTransferIssue.INVALID_FILE)
                        currentCoroutineContext().ensureActive()
                    }
                    document
                } catch (failure: Exception) {
                    // Only delete the leaf we just created, not the selected folder or another file.
                    withContext(NonCancellable) {
                        runCatching { DocumentsContract.deleteDocument(resolver, document) }
                            .exceptionOrNull()?.let(failure::addSuppressed)
                    }
                    throw failure
                }
            }
        }
    }

    suspend fun delete(id: String): Unit = io {
        scheduling.withLock {
            store.exclusive {
                val manifest = requireManifest(id)
                withContext(NonCancellable) {
                    if (ImageModelCatalog.downloadable(id) != null || id.startsWith("hub:")) {
                        stopWork(id)
                        suppressLatest(id)
                    }
                    store.delete(manifest)
                    dao.delete(id)
                    if (id.startsWith("hub:")) hubDao?.delete(id)
                    refreshStatus()
                }
            }
        }
    }

    suspend fun clearAll(): Unit = io {
        scheduling.withLock {
            store.exclusive {
                withContext(NonCancellable) {
                    ImageModelCatalog.entries.filter { ImageModelCatalog.downloadable(it.id) != null }.forEach {
                        stopWork(it.id)
                        suppressLatest(it.id)
                    }
                    hubDao?.all()?.forEach { stopWork(it.id); suppressLatest(it.id) }
                    store.deleteAll()
                    dao.clear()
                    hubDao?.clear()
                    refreshStatus()
                }
            }
        }
    }

    suspend fun bytesUsed(): Long = io { store.bytesUsed() }

    /** Schedules a reviewed download only after the user accepts that exact revision's terms. */
    suspend fun download(id: String, acceptedLicenseId: String): Unit = io {
        scheduling.withLock {
            store.exclusive {
                val manifest = requireAuthorizedDownload(id, acceptedLicenseId)
                if (dao.get(id) != null && store.filesReady(manifest)) return@exclusive
                checkDeviceFit(manifest)
                val network = if (settings.getSettings().wifiOnlyDownloads) NetworkType.UNMETERED else NetworkType.CONNECTED
                val request = OneTimeWorkRequestBuilder<ImageModelDownloadWorker>()
                    .addTag("$ENQUEUED_TAG${System.currentTimeMillis()}")
                    .setInputData(workDataOf(
                        ImageModelDownloadWorker.MODEL_ID to id,
                        ImageModelDownloadWorker.ACCEPTED_LICENSE to acceptedLicenseId,
                    ))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(network).setRequiresStorageNotLow(true).build())
                    .build()
                manager.enqueueUniqueWork(workName(id), ExistingWorkPolicy.KEEP, request).await()
                refreshStatus()
            }
        }
    }

    fun observeDownloadStatus(id: String): Flow<ImageModelDownloadStatus> {
        return combine(workInfos(id), dao.observeAll(), statusRefresh) { work, installed, _ ->
            val manifest = ImageModelCatalog.downloadable(id) ?: resolveManifest(id)
                ?: return@combine presentImageDownload(null, 0L, 0L, 0L, false)
            val total = manifest.files.sumOf { it.sizeBytes }
            val suppressedWork = preferences.getString(id, null)
            val selected = pickLatestWork(work)?.takeUnless { it.id.toString() == suppressedWork }
            presentImageDownload(
                work = selected?.toDownloadSnapshot(),
                partialBytes = store.partialDownloadBytes(manifest),
                totalBytes = total,
                storageMargin = manifest.requiredFreeBytes() - total,
                installed = installed.any { it.id == id } && store.filesReady(manifest),
            )
        }.flowOn(Dispatchers.IO).distinctUntilChanged()
    }

    /** Every image model with its download, the ones from Hugging Face included, and the licence that lets it continue. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeDownloads(): Flow<List<ImageModelDownload>> {
        val tested = ImageModelCatalog.downloadChoices(Int.MAX_VALUE).map { it.manifest to it.license.id }
        val community = hubDao?.observeAll()?.map { rows ->
            checkHubRestore()
            rows.mapNotNull { row -> runCatching { row.verifiedManifest() to row.acceptanceId }.getOrNull() }
        } ?: flowOf(emptyList())
        return community.distinctUntilChanged().flatMapLatest { extra ->
            combine((tested + extra).map { (manifest, license) ->
                observeDownloadStatus(manifest.id).map { ImageModelDownload(manifest, it, license) }
            }) { it.toList() }
        }.flowOn(Dispatchers.IO)
    }

    /** Pause stops the WorkManager job but retains the prefix and its validated size budget. */
    suspend fun pauseDownload(id: String): Unit = io {
        scheduling.withLock {
            requireDownload(id)
            stopWork(id)
            // Wait for transport cancellation/file close before reporting a stable paused prefix.
            downloadMutations.withLock { refreshStatus() }
        }
    }

    /** Cancel discards only staged download files; an already installed model is not removed. */
    suspend fun cancelDownload(id: String): Unit = io {
        scheduling.withLock {
            val manifest = requireDownload(id)
            withContext(NonCancellable) {
                stopWork(id)
                downloadMutations.withLock {
                    store.discardDownload(manifest)
                    if (id.startsWith("hub:") && dao.get(id) == null) hubDao?.delete(id)
                    suppressLatest(id)
                    refreshStatus()
                }
            }
        }
    }

    internal suspend fun downloadVerified(
        id: String,
        acceptedLicenseId: String?,
        onProgress: (downloaded: Long, total: Long, verifying: Boolean) -> Unit,
    ): ImageModel = io {
        downloadMutations.withLock {
            store.exclusive {
                val manifest = requireAuthorizedDownload(id, acceptedLicenseId)
                val installed = dao.get(id)
                val directory = store.directory(id)
                val coroutine = currentCoroutineContext()
                if (installed != null && store.filesReady(manifest) &&
                    manifest.verifyFiles(directory) { coroutine.ensureActive() }.isSuccess
                ) {
                    return@exclusive ImageModel(manifest, installed.addedAtMillis, installed.isImported)
                }
                checkDeviceFit(manifest)
                val staging = store.downloadDirectory(manifest)
                val total = manifest.files.sumOf { it.sizeBytes }
                var completed = 0L
                onProgress(store.partialDownloadBytes(manifest), total, false)
                try {
                    for (file in manifest.files) {
                        coroutine.ensureActive()
                        val part = staging.resolve(file.name)
                        if (part.length() != file.sizeBytes) {
                            transport.download(checkNotNull(file.downloadUrl), part, file.sizeBytes) { bytes ->
                                onProgress(completed + bytes, total, false)
                            }
                        }
                        completed += file.sizeBytes
                        onProgress(completed, total, false)
                    }
                    onProgress(total, total, true)
                    if (manifest.verifyFiles(staging) { coroutine.ensureActive() }.isFailure) {
                        transferError(ImageModelTransferIssue.INVALID_FILE)
                    }
                    val promoted = store.promote(manifest, staging)
                    if (!promoted) store.discardDownload(manifest)
                    recordInstall(manifest, promoted, isImported = false)
                } catch (failure: ImageModelTransferException) {
                    if (failure.reason == ImageModelTransferIssue.INVALID_FILE) store.discardDownload(manifest)
                    throw failure
                } finally {
                    refreshStatus()
                }
            }
        }
    }

    /**
     * Downloads and imports only need room on disk. Whether this phone has the RAM to run the
     * model is decided when Image Studio loads it, so a too-large model can still be saved.
     */
    private fun checkDeviceFit(manifest: ImageModelManifest) {
        store.requireFreeBytes(manifest.requiredFreeBytes() - store.partialDownloadBytes(manifest))
    }

    private suspend fun stopWork(id: String) {
        manager.cancelUniqueWork(workName(id)).await()
    }

    private fun workInfos(id: String) = manager.getWorkInfosForUniqueWorkFlow(workName(id))

    private suspend fun suppressLatest(id: String) {
        val cancelledWork = pickLatestWork(workInfos(id).first())?.id?.toString()
        // Persist the discard marker so a failed previous job cannot reappear after relaunch.
        if (!preferences.edit().putString(id, cancelledWork).commit()) {
            transferError(ImageModelTransferIssue.IO)
        }
    }

    private fun refreshStatus() {
        statusRefresh.update { it + 1 }
    }

    private fun pickLatestWork(list: List<WorkInfo>): WorkInfo? =
        list.maxWithOrNull(compareBy<WorkInfo> { !it.state.isFinished }.thenBy { info ->
            info.tags.firstNotNullOfOrNull { tag ->
                tag.takeIf { it.startsWith(ENQUEUED_TAG) }?.removePrefix(ENQUEUED_TAG)?.toLongOrNull()
            } ?: 0L
        })

    private fun WorkInfo.toDownloadSnapshot() = DownloadWorkSnapshot(
        stage = when (state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadWorkStage.QUEUED
            WorkInfo.State.RUNNING -> DownloadWorkStage.RUNNING
            WorkInfo.State.CANCELLED -> DownloadWorkStage.CANCELLED
            WorkInfo.State.SUCCEEDED -> DownloadWorkStage.SUCCEEDED
            WorkInfo.State.FAILED -> DownloadWorkStage.FAILED
        },
        verifying = progress.getBoolean(ImageModelDownloadWorker.VERIFYING, false),
        bytesPerSecond = progress.getLong(ImageModelDownloadWorker.BYTES_PER_SECOND, 0L),
        issue = outputData.getString(ImageModelDownloadWorker.ERROR)?.let { code ->
            ImageModelTransferIssue.entries.firstOrNull { it.name == code }
        },
    )

    private suspend fun recordInstall(
        manifest: ImageModelManifest,
        promoted: Boolean,
        isImported: Boolean,
    ): ImageModel =
        withContext(NonCancellable) {
            try {
                val row = if (promoted) null else dao.get(manifest.id)
                // Reusing an installed record never relabels its origin. A recovered copy
                // without a row is only reconstructed after a full verified import/download.
                val saved = row ?: ImageModelEntity(manifest.id, System.currentTimeMillis(), isImported)
                    .also { dao.upsert(it) }
                ImageModel(manifest, saved.addedAtMillis, saved.isImported)
            } catch (failure: Exception) {
                if (promoted) {
                    runCatching { store.delete(manifest) }.exceptionOrNull()?.let(failure::addSuppressed)
                }
                throw failure
            }
        }

    private suspend fun requireManifest(id: String) = resolveManifest(id) ?: transferError(ImageModelTransferIssue.UNAVAILABLE)
    private suspend fun requireDownload(id: String) =
        (if (id.startsWith("hub:")) resolveManifest(id) else ImageModelCatalog.downloadable(id))
            ?: transferError(ImageModelTransferIssue.UNAVAILABLE)
    internal suspend fun requireAuthorizedDownload(id: String, acceptedLicenseId: String?): ImageModelManifest {
        if (id.startsWith("hub:")) {
            checkHubRestore()
            if (!com.ai.tinymodels.BuildConfig.IMAGE_HUB_BROWSE) transferError(ImageModelTransferIssue.UNAVAILABLE)
            val row = hubDao?.get(id) ?: transferError(ImageModelTransferIssue.UNAVAILABLE)
            if (acceptedLicenseId != row.acceptanceId) transferError(ImageModelTransferIssue.LICENSE_REQUIRED)
            return runCatching { row.verifiedManifest() }.getOrElse {
                transferError(ImageModelTransferIssue.INVALID_FILE)
            }
        }
        requireDownload(id)
        return ImageModelCatalog.authorizedDownload(id, acceptedLicenseId)
            ?: transferError(ImageModelTransferIssue.LICENSE_REQUIRED)
    }

    private fun workName(id: String) = "image-model-download:$id"

    private companion object {
        const val ENQUEUED_TAG = "image-model-enqueued:"
        const val MIB = 1024L * 1024L
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ImageModelTransferException) {
            throw failure
        } catch (failure: Exception) {
            throw ImageModelTransferException(ImageModelTransferIssue.IO, failure)
        }
    }
}
