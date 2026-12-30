package com.ai.tinymodels.feature.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.domain.usecase.model.DownloadModelUseCase
import com.ai.tinymodels.domain.usecase.model.mergeDownloadRows
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.feature.models.downloaded.DownloadedLibrary
import com.ai.tinymodels.feature.models.downloaded.Essential
import com.ai.tinymodels.feature.models.downloaded.EssentialModels
import com.ai.tinymodels.feature.models.downloaded.LibrarySources
import com.ai.tinymodels.feature.models.downloaded.Transfer
import com.ai.tinymodels.feature.models.downloaded.TransferSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

@HiltViewModel
internal class DownloadedModelsViewModel @Inject constructor(
    private val modelRepository: ModelRepository,
    private val modelManager: ModelManager,
    private val downloadUseCase: DownloadModelUseCase,
    sources: LibrarySources,
    private val imageModels: ImageModelRepository,
    private val essentials: EssentialModels,
) : ViewModel() {

    private val _libraryFailed = MutableStateFlow(false)
    val libraryFailed = _libraryFailed.asStateFlow()
    private val reads = MutableStateFlow(0)
    fun readAgain() { _libraryFailed.value = false; reads.value++ }

    private val _removalError = MutableStateFlow<Int?>(null)
    val removalError = _removalError.asStateFlow()

    /** Parent metadata (one row per model) for the downloaded list. */
    val models: StateFlow<List<DownloadedModel>> =
        modelRepository.observeDownloadedModels()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** All DOWNLOADED files (children), grouped by model in the UI.
     *
     * Only files still present on disk are shown: if the underlying model
     * file was deleted outside the app (e.g. via Files), the stale
     * DB row is hidden instead of offered for chat.
     */
    private val filesHere = modelRepository.observeDownloadedFiles().map { files -> files.filter { it.isFileAvailable() } }

    val downloadedFiles: StateFlow<List<DownloadedModelFile>> =
        filesHere
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Every download the user can act on: live WorkManager jobs plus stopped
     * files restored from Room. Both are merged here so the downloads section
     * never loses a paused download when its job disappears.
     */
    val downloads: StateFlow<List<ActiveDownload>> =
        combine(
            downloadUseCase.observeActiveDownloads(),
            modelRepository.observeUnfinishedFiles()
        ) { active, unfinished ->
            mergeDownloadRows(active, unfinished) { modelId, fileName ->
                downloadUseCase.partialBytes(modelId, fileName)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Everything the Downloaded screen shows; null until it was read once. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val library: StateFlow<DownloadedLibrary?> = reads.flatMapLatest {
        sources.library(filesHere.flowOn(Dispatchers.IO), downloads).catch { _libraryFailed.value = true }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _downloadProblem = MutableStateFlow(false)
    /** A download could not be paused, continued or dropped. */
    val downloadProblem = _downloadProblem.asStateFlow()
    fun problemShown() { _downloadProblem.value = false }

    fun pause(transfer: Transfer) = change(transfer) { source ->
        when (source) {
            is TransferSource.Text -> pauseDownload(source.download)
            is TransferSource.Picture -> imageModels.pauseDownload(source.manifest.id)
            is TransferSource.Helper -> essentials.pause(source.which)
        }
    }

    fun resume(transfer: Transfer) = change(transfer) { source ->
        when (source) {
            is TransferSource.Text -> resumeDownload(source.download)
            is TransferSource.Picture -> imageModels.download(source.manifest.id, checkNotNull(source.licenseId))
            is TransferSource.Helper -> essentials.download(source.which)
        }
    }

    fun drop(transfer: Transfer) = change(transfer) { source ->
        when (source) {
            is TransferSource.Text -> cancelDownload(source.download)
            is TransferSource.Picture -> imageModels.cancelDownload(source.manifest.id)
            is TransferSource.Helper -> essentials.discard(source.which)
        }
    }

    fun download(which: Essential) { viewModelScope.launch(Dispatchers.IO) { essentials.download(which) } }

    private fun change(transfer: Transfer, action: suspend (TransferSource) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                action(transfer.source)
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                _downloadProblem.value = true
            }
        }
    }

    /** Pause a running download; partial bytes stay on disk for Resume. */
    fun pauseDownload(download: ActiveDownload) {
        download.workId?.let { downloadUseCase.pauseActive(it) }
        val fileName = download.fileName ?: return
        viewModelScope.launch(Dispatchers.IO) {
            // The worker also writes PAUSED when it unwinds, but that lands a
            // moment later — writing it here makes the row respond immediately.
            // Never downgrade a file that finished before the cancel arrived.
            val current = modelRepository.getModelFile(download.modelId, fileName)?.status
            if (current != FileDownloadStatus.DOWNLOADED) {
                modelRepository.updateFileStatus(
                    download.modelId,
                    fileName,
                    FileDownloadStatus.PAUSED,
                    sizeBytes = download.totalBytes.takeIf { it > 0L }
                )
            }
        }
    }

    /** Continue a stopped download from the bytes already on disk. */
    fun resumeDownload(download: ActiveDownload) {
        val fileName = download.fileName ?: return
        viewModelScope.launch(Dispatchers.IO) {
            // Flip the row immediately: enqueueing is async, and a Resume that
            // looks dead until WorkManager reports RUNNING reads as a no-op.
            modelRepository.updateFileStatus(
                download.modelId,
                fileName,
                FileDownloadStatus.DOWNLOADING,
                sizeBytes = download.totalBytes.takeIf { it > 0L }
            )
            downloadUseCase.resumeFile(download.modelId, fileName, download.totalBytes)
        }
    }

    /** Throw away a download and its partial bytes (confirmed by the UI). */
    fun cancelDownload(download: ActiveDownload) {
        viewModelScope.launch(Dispatchers.IO) {
            download.workId?.let { downloadUseCase.cancelActive(it) }
            val fileName = download.fileName ?: return@launch
            downloadUseCase.cancelFile(download.modelId, fileName)
            downloadUseCase.discardPartial(download.modelId, fileName)
            modelRepository.updateFileStatus(
                download.modelId, fileName, FileDownloadStatus.NOT_DOWNLOADED
            )
            // The worker marks in-flight files PAUSED on cancellation in a
            // NonCancellable block; re-apply after it settles so Cancel does not
            // briefly look like a paused, resumable download.
            delay(500)
            downloadUseCase.discardPartial(download.modelId, fileName)
            modelRepository.updateFileStatus(
                download.modelId, fileName, FileDownloadStatus.NOT_DOWNLOADED
            )
        }
    }

    /** Id of the model currently loaded in memory, if any. */
    val activeModelId: String? get() = modelManager.loadedModelId

    private val _totalSizeBytes = MutableStateFlow(0L)
    val totalSizeBytes: StateFlow<Long> = _totalSizeBytes.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.Default) {
            downloadedFiles.collect { files -> _totalSizeBytes.value = files.sumOf { it.sizeBytes } }
        }
    }

    /**
     * True when the model file still exists on disk.
     * `localPath` is the model directory; the file lives inside it.
     */
    private fun DownloadedModelFile.isFileAvailable(): Boolean {
        val dir = localPath ?: return false
        return try {
            File(dir, fileName.substringAfterLast("/")).exists()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Delete a downloaded model. If it is the model currently loaded in memory,
     * unload it from the engine first so we never delete a file out from under a
     * live inference session.
     */
    fun delete(model: DownloadedModel) {
        viewModelScope.launch(Dispatchers.Default) {
            _removalError.value = null
            try {
                guardModelRemoval(modelManager, model.modelId, File(model.localPath)) {
                    modelRepository.deleteDownloadedModel(model.modelId)
                }
            } catch (failure: ModelRemovalUnavailable) {
                _removalError.value = failure.reason
            }
        }
    }
}
