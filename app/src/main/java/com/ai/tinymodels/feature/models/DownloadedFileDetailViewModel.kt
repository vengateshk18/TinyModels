package com.ai.tinymodels.feature.models

import com.ai.tinymodels.feature.server.thinksBeforeAnswering
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.feature.models.downloaded.declaredContext
import com.ai.tinymodels.feature.models.downloaded.declaredParameters
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

@HiltViewModel
class DownloadedFileDetailViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val modelRepository: ModelRepository,
    private val settingsRepository: SettingsRepository,
    private val modelManager: ModelManager
) : ViewModel() {

    private val modelId: String = checkNotNull(savedStateHandle["modelId"])
    private val fileName: String = checkNotNull(savedStateHandle["fileName"])

    data class UiState(
        val isLoading: Boolean = true,
        val fileInfo: DownloadedModelFile? = null,
        val error: String? = null,
        val isLoadingModel: Boolean = false, // Kept for backward compat — always false now
        val loadModelError: String? = null,
        val isDeleting: Boolean = false,
        val deleteError: String? = null,
        val isExporting: Boolean = false,
        val exportMessage: String? = null,
        /** Real context window parsed from GGUF metadata (null when unknown). */
        val ggufContextTokens: Int? = null,
        /** Whether a companion mmproj (vision projector) sits next to the file. */
        val mmprojPresent: Boolean = false,
        /**
         * True when this file IS the vision projector (`mmproj`), not a
         * runnable language model. Such files cannot be loaded for chat.
         */
        val isVisionProjector: Boolean = false,
        /**
         * True while the GGUF header parse (context window + vision) is still
         * running. The screen renders file info immediately and only shows a
         * small inline loader on those two rows until this flips to false.
         */
        val ggufMetaLoading: Boolean = false,
        val thinking: Boolean = false,
        /** Files that only this model needs. They are shown as a part of it and are deleted with it. */
        val photoReaders: List<DownloadedModelFile> = emptyList(),
        /** From the file itself, for names that do not tell it. */
        val parameters: String? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.update {
                it.copy(isLoading = true, error = null, ggufContextTokens = null, mmprojPresent = false, ggufMetaLoading = false)
            }
            val fileInfo = modelRepository.getModelFile(modelId, fileName)
            if (fileInfo == null) {
                _uiState.update { it.copy(isLoading = false, error = context.getString(R.string.downloaded_file_error_not_found)) }
                return@launch
            }

            val isGguf = fileInfo.fileName.endsWith(".gguf", ignoreCase = true)
            val isProjector = fileInfo.fileName.isVisionProjectorFile()

            // Phase 1 — show the screen as soon as the cheap DB read returns.
            // The full-screen spinner is released here; only the GGUF metadata
            // rows below are still pending (and they render an inline loader).
            _uiState.update {
                it.copy(
                    isLoading = false,
                    fileInfo = fileInfo,
                    isVisionProjector = isProjector,
                    thinking = !isProjector && thinksBeforeAnswering(fileInfo),
                    ggufMetaLoading = isGguf && !isProjector
                )
            }

            // Phase 2 — parse GGUF header (context window) + scan for a
            // companion mmproj (vision). Disk I/O runs off the main thread and
            // updates the two rows in place once ready. A projector has no
            // context window of its own, so there is nothing to parse.
            if (!isGguf || isProjector) return@launch
            val readers = photoReadersOf(fileInfo)
            var parameters: String? = null
            var ctx: Int? = null
            var mmproj = false
            localFile(fileInfo)?.let { file ->
                ctx = declaredContext(file)
                parameters = declaredParameters(file)
                mmproj = file.parentFile?.listFiles()
                    ?.any { it.isFile && it.name.contains("mmproj", ignoreCase = true) } == true
            }
            _uiState.update {
                it.copy(ggufMetaLoading = false, ggufContextTokens = ctx, mmprojPresent = mmproj, photoReaders = readers, parameters = parameters)
            }
        }
    }

    private suspend fun photoReadersOf(model: DownloadedModelFile): List<DownloadedModelFile> {
        val here = modelRepository.observeModelFiles(modelId).first().filter { it.status == FileDownloadStatus.DOWNLOADED && it.fileName != model.fileName }
        val (readers, models) = here.partition { it.fileName.isVisionProjectorFile() }
        return if (models.isEmpty()) readers else emptyList()
    }

    private fun localFile(fileInfo: DownloadedModelFile): File? {
        val dir = fileInfo.localPath ?: return null
        return File(dir, fileInfo.fileName.substringAfterLast("/")).takeIf { it.exists() }
    }

    /**
     * Navigate to chat room, passing [modelId] as a preferred model.
     * Model loading happens exclusively inside [ChatViewModel] so the
     * loading dialog is always visible in the chat room.
     */
    fun onStartChat(onSuccess: (preferredModelId: String) -> Unit) {
        val fileInfo = _uiState.value.fileInfo ?: return

        // Projectors are companions for a multimodal model, never loadable.
        if (fileInfo.fileName.isVisionProjectorFile()) {
            _uiState.update {
                it.copy(
                    loadModelError = context.getString(R.string.downloaded_file_projector_error)
                )
            }
            return
        }

        // Validate the file still exists on disk before navigating.
        val localPath = fileInfo.localPath
        if (localPath != null) {
            val file = File(localPath, fileName.substringAfterLast("/"))
            if (!file.exists()) {
                _uiState.update {
                    it.copy(loadModelError = context.getString(R.string.downloaded_file_error_not_on_disk))
                }
                return
            }
        }

        // Navigate — do NOT call modelManager.loadModel() here.
        onSuccess(modelId)
    }

    fun onDelete(onSuccess: (parentModelDeleted: Boolean) -> Unit) {
        val state = _uiState.value
        val fileInfo = state.fileInfo ?: return
        if (state.isDeleting) return
        _uiState.update { it.copy(isDeleting = true, deleteError = null) }

        viewModelScope.launch {
            val parentModelDeleted = try {
                withContext(Dispatchers.IO) {
                    val file = localFile(fileInfo)
                    var parentDeleted = false
                    guardModelRemoval(modelManager, modelId, file?.parentFile) {
                        // Asked again: another version may have arrived since the page opened.
                        val readers = if (fileInfo.fileName.isVisionProjectorFile()) emptyList() else photoReadersOf(fileInfo)
                        for (part in listOf(fileInfo) + readers) {
                            val onDisk = localFile(part)
                            check(onDisk == null || onDisk.delete() || !onDisk.exists()) {
                                context.getString(R.string.downloaded_file_error_delete_failed)
                            }
                            modelRepository.deleteModelFile(modelId, part.fileName)
                        }
                        parentDeleted = modelRepository.observeModelFiles(modelId).first().none {
                            it.status == FileDownloadStatus.DOWNLOADED ||
                                it.status == FileDownloadStatus.PAUSED || it.status == FileDownloadStatus.DOWNLOADING
                        }
                        if (parentDeleted) modelRepository.deleteDownloadedModel(modelId)
                    }
                    parentDeleted
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    val reason = (e as? ModelRemovalUnavailable)?.reason ?: R.string.downloaded_file_error_delete_failed
                    it.copy(deleteError = context.getString(reason))
                }
                return@launch
            } finally {
                _uiState.update { it.copy(isDeleting = false) }
            }

            onSuccess(parentModelDeleted)
        }
    }

    fun clearDeleteError() {
        _uiState.update { it.copy(deleteError = null) }
    }

    fun clearLoadError() {
        _uiState.update { it.copy(loadModelError = null) }
    }

    /**
     * Export this file to a user-picked folder (SAF tree URI).
     * The result is surfaced via [UiState.exportMessage] for a snackbar.
     */
    fun exportFile(destinationUri: android.net.Uri) {
        val fileInfo = _uiState.value.fileInfo ?: return
        _uiState.update { it.copy(isExporting = true, exportMessage = null) }

        viewModelScope.launch(Dispatchers.IO) {
            when (val result = modelRepository.exportModelFile(modelId, fileName, destinationUri)) {
                is AppResult.Success -> _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportMessage = context.getString(
                            R.string.downloaded_file_exported,
                            fileName.substringAfterLast("/")
                        )
                    )
                }
                is AppResult.Error -> _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportMessage = context.getString(
                            R.string.downloaded_file_export_failed,
                            result.error.message
                        )
                    )
                }
            }
        }
    }

    fun consumeExportMessage() {
        _uiState.update { it.copy(exportMessage = null) }
    }
}
