package com.ai.tinymodels.feature.models.downloaded

import android.content.Context
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.core.common.StorageUtils
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.inference.ModelManager.EngineState
import com.ai.tinymodels.core.inference.ModelContextInspector
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.data.imagegen.PictureUse
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.core.inference.gguf.GgufMetadataReader
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.feature.imagegen.StudioState
import com.ai.tinymodels.feature.imagegen.imageStudioSessions
import com.ai.tinymodels.feature.models.ModelCardFacts
import com.ai.tinymodels.feature.models.imageCatalogRepo
import com.ai.tinymodels.feature.models.screens.downloadedTextFacts
import com.ai.tinymodels.feature.server.AppServerController
import com.ai.tinymodels.feature.server.ServerAbilities
import com.ai.tinymodels.feature.server.ServerModel
import com.ai.tinymodels.feature.server.ServerState
import com.ai.tinymodels.feature.server.with
import com.ai.tinymodels.feature.server.withDownloadedMetadata
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Puts together all models on this phone from the places that keep them. It reads files and never loads a model. */
internal class LibrarySources @Inject constructor(
    @ApplicationContext private val context: Context,
    private val models: ModelRepository,
    private val chats: ChatRepository,
    private val engine: ModelManager,
    private val imageModels: ImageModelRepository,
    private val pictures: GeneratedImageRepository,
    private val essentials: EssentialModels,
    private val storage: StorageUtils,
) {
    fun library(files: Flow<List<DownloadedModelFile>>, downloads: Flow<List<ActiveDownload>>): Flow<DownloadedLibrary> {
        essentials.refresh()
        val loaded = engine.engineState.map { (it as? EngineState.Ready)?.model?.modelId }.distinctUntilChanged()
        val serving = AppServerController.state.map { (it as? ServerState.Running)?.modelId }.distinctUntilChanged()
        val use = chats.observeSavedReplies().map(::textModelUse).catch { emit(emptyMap()) }.distinctUntilChanged()
        val texts = combine(files, models.observeDownloadedModels(), use, loaded, serving, ::textModels)
        val loading = combine(downloads.map { rows -> rows.map { it.asTransfer() } }, imageTransfers()) { text, image -> text + image }
        return combine(texts, installedPictures(), essentials.observeAll(), loading, freeSpace()) { text, image, helpers, transfers, free ->
            DownloadedLibrary(text, image, helpers, transfers + helpers.mapNotNull { it.asTransfer() }, free)
        }.flowOn(Dispatchers.IO)
    }

    /** Android does not tell when space is used or freed, so look now and then while the list is open. */
    private fun freeSpace(): Flow<Long> = flow {
        while (true) { emit(storage.freeBytes()); delay(3_000) }
    }.distinctUntilChanged { old, new -> abs(old - new) < 20_000_000 }

    private fun nameOf(manifest: ImageModelManifest) = manifest.displayName?.let(::friendlyPictureName) ?: context.getString(manifest.displayNameRes)

    private fun installedPictures(): Flow<List<PictureModel>> {
        if (!BuildConfig.IMAGE_STUDIO_PREVIEW) return flowOf(emptyList())
        val working = imageStudioSessions.state.map { (it as? StudioState.Active)?.modelId }.distinctUntilChanged()
        return combine(imageModels.observeModels(), pictures.observeUse().catch { emit(emptyList()) }, working) { installed, use, busy ->
            pictureModels(installed, use, busy, ::nameOf)
        }
    }

    private fun imageTransfers(): Flow<List<Transfer>> =
        if (!BuildConfig.IMAGE_STUDIO_PREVIEW) flowOf(emptyList())
        else imageModels.observeDownloads().map { rows ->
            rows.mapNotNull { it.status.asTransfer(it.manifest, nameOf(it.manifest), it.licenseId) }
        }.catch { emit(emptyList()) }
}

/** What has to be read from the file itself. Kept until the file changes, because lists ask for it often. */
private data class FileFacts(val parameters: String?, val quantization: String?, val context: Int?, val sees: Boolean, val thinking: Boolean)

private val knownFacts = ConcurrentHashMap<String, FileFacts>()

private fun factsOf(row: DownloadedModelFile, file: File, readerBytes: Long): FileFacts =
    knownFacts.getOrPut("${file.path}|${file.length()}|${file.lastModified()}|$readerBytes") {
        val model = ServerModel(row, file.path).withDownloadedMetadata()
        val abilities = ServerAbilities().with(model)
        FileFacts(
            declaredParameters(file), model.quantization,
            declaredContext(file), abilities.photos, abilities.thinking
        )
    }

/** What the model was made for, even if a phone cannot use that much. */
internal fun declaredContext(file: File): Int? =
    (if (file.extension.equals("gguf", true)) runCatching { GgufMetadataReader.read(file).contextLength }.getOrNull()?.takeIf { it > 0 } else null)
        ?: runCatching { ModelContextInspector.detectContext(file) }.getOrNull()

/** "4.6B", as its maker wrote it into the file. */
internal fun declaredParameters(file: File): String? =
    if (!file.extension.equals("gguf", true)) null
    else (runCatching { GgufMetadataReader.read(file) }.getOrNull()?.values?.get("general.size_label") as? String)?.takeIf { it.length <= 6 }

internal fun textModels(
    files: List<DownloadedModelFile>, parents: List<DownloadedModel>, use: Map<String, ModelUse>, loaded: String?, serving: String?
): List<TextModel> {
    val tags = parents.associate { it.modelId to it.pipelineTag }
    return joinPhotoReaders(files).map { (row, readerBytes) ->
        val file = File(row.localPath.orEmpty(), row.fileName.substringAfterLast('/'))
        val facts = downloadedTextFacts(row)
        val read = factsOf(row, file, readerBytes)
        val alone = row.fileName.isVisionProjectorFile()
        TextModel(
            file = row, name = friendlyModelName(row),
            maker = facts.publisher, parameters = facts.parameters ?: read.parameters, quantization = facts.quantization ?: read.quantization,
            context = ModelCardFacts.formatContext(read.context).takeUnless { alone },
            photos = if (alone) PhotoReader.NONE else photoReader(read.sees, tags[row.modelId], row.format),
            thinking = read.thinking && !alone, photoReaderBytes = readerBytes,
            addedAt = file.lastModified(), use = use[row.modelId] ?: ModelUse(),
            state = when {
                alone -> TextModelState.IDLE
                serving == ServerModel(row, file.path).id -> TextModelState.SERVING
                loaded == row.modelId -> TextModelState.IN_MEMORY
                else -> TextModelState.IDLE
            }
        )
    }
}

internal fun pictureModels(
    installed: List<ImageModel>, use: List<PictureUse>, working: String?, name: (ImageModelManifest) -> String
): List<PictureModel> {
    val byModel = use.associateBy { it.modelId }
    return installed.map { model ->
        val made = byModel[model.id]
        PictureModel(
            model, name(model.manifest), imageCatalogRepo(model.manifest)?.substringBefore('/'), made?.newest,
            ModelUse(made?.lastAt, made?.count ?: 0, made?.msPerPicture?.takeIf { it > 0 }?.let { 1000f / it }), working == model.id
        )
    }
}

/** Image models that an older version saved among the chat models have cards of their own. */
internal fun DownloadedLibrary.withoutFiles(files: Set<Pair<String, String>>): DownloadedLibrary =
    if (files.isEmpty()) this else copy(texts = texts.filterNot { (it.file.modelId to it.file.fileName) in files })
