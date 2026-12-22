package com.ai.tinymodels.feature.models

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.core.imagegen.DiffusionGgufProbe
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.usecase.model.DownloadPaths
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class LegacyImageDownload(val row: DownloadedModelFile, val catalogId: String?) {
    fun matchesQuery(query: String): Boolean {
        val term = query.trim()
        return row.fileName.contains(term, ignoreCase = true) || row.modelId.contains(term, ignoreCase = true)
    }
}

@HiltViewModel
internal class LegacyImageDownloadsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val models: ModelRepository,
    private val images: ImageModelRepository,
    private val modelManager: ModelManager,
) : ViewModel() {
    private val scanned = mutableMapOf<File, Pair<Pair<Long, Long>, LegacyImageDownload?>>()
    val files = models.observeDownloadedFiles().map { rows ->
        val ggufs = rows.filter {
            it.fileName.endsWith(".gguf", ignoreCase = true) && !it.fileName.isVisionProjectorFile()
        }
        val current = ggufs.mapTo(mutableSetOf(), ::source)
        scanned.keys.retainAll(current)
        ggufs.mapNotNull { classify(it) }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()

    private fun source(row: DownloadedModelFile): File =
        DownloadPaths.finalFile(context.filesDir, row.modelId, row.fileName)

    private suspend fun classify(row: DownloadedModelFile): LegacyImageDownload? {
        val file = source(row)
        if (!file.isFile) return null
        val stamp = file.length() to file.lastModified()
        scanned[file]?.let { (previous, cached) ->
            if (previous == stamp) return cached
        }
        val candidate = inspect(row)
        scanned[file] = stamp to candidate
        return candidate
    }

    private suspend fun inspect(row: DownloadedModelFile): LegacyImageDownload? {
        val file = source(row)
        if (!java.nio.file.Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return null
        val coroutine = currentCoroutineContext()
        val kind = try {
            file.inputStream().use { input -> DiffusionGgufProbe.sniff(input) { coroutine.ensureActive() } }
        } catch (_: java.io.IOException) { return null }
        val name = ImageModelCatalog.withImportName(file.name)
        val pinnedFile = name?.takeIf { it.files.single().sizeBytes == file.length() }
        val detectedDiffusion = kind == DiffusionGgufProbe.Kind.DIFFUSION_GGUF
        if (!detectedDiffusion && (kind != DiffusionGgufProbe.Kind.AMBIGUOUS_GGUF || pinnedFile == null)) return null
        val catalog = pinnedFile ?: ImageModelCatalog.forGgufImportSize(file.length()).takeIf { name == null }
        return LegacyImageDownload(row, catalog?.id)
    }

    fun clearError() { _failed.value = false }

    fun move(item: LegacyImageDownload) {
        val catalogId = item.catalogId ?: return
        if (BuildConfig.IMAGE_STUDIO_PREVIEW) mutate(item, catalogId)
    }

    fun remove(item: LegacyImageDownload) = mutate(item, null)

    private fun mutate(item: LegacyImageDownload, installId: String?) {
        if (!_busy.compareAndSet(expect = false, update = true)) return
        _failed.value = false
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val row = item.row
                    val source = source(row)
                    guardModelRemoval(modelManager, row.modelId, source.parentFile) {
                        val current = models.getModelFile(row.modelId, row.fileName)
                        check(current?.status == FileDownloadStatus.DOWNLOADED)
                        // Re-classify while mutation is excluded: an old card must not remove
                        // an unrelated replacement. A move validates the full length and hash.
                        val detected = inspect(row)
                        check(detected != null && (installId == null || detected.catalogId == installId))
                        if (installId != null) images.recoverLegacyDownload(installId, source)
                        withContext(NonCancellable) {
                            check(source.delete() || !source.exists())
                            models.deleteModelFile(row.modelId, row.fileName)
                            if (models.observeModelFiles(row.modelId).first().none {
                                    it.status == FileDownloadStatus.DOWNLOADED ||
                                        it.status == FileDownloadStatus.PAUSED ||
                                        it.status == FileDownloadStatus.DOWNLOADING
                                }) models.deleteDownloadedModel(row.modelId)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _failed.value = true
            } finally {
                _busy.value = false
            }
        }
    }
}
