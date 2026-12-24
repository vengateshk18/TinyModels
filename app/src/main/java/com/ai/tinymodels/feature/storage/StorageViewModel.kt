package com.ai.tinymodels.feature.storage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@HiltViewModel
class StorageViewModel @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val storage: StorageData
) : ViewModel() {
    private val running = AtomicBoolean()
    private val _state = MutableStateFlow<StorageUiState>(StorageUiState.Loading)
    val state = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = updateStorage()
    fun clearGeneratedImages() = updateStorage { images.deleteAll() }
    fun clearChatWallpapers() = updateStorage { images.cleanWallpapers(clearReferences = true) }
    fun clearImageModels() = updateStorage { removeImageModels() }
    fun clearGames() = updateStorage { removeGames() }
    fun clearDocuments() = updateStorage { removeDocuments() }
    fun clearAddOns() = updateStorage { removeAddOns() }
    fun clearDiscoverCache() = updateStorage { removeDiscoverCache() }
    fun clearDiscoverFollows() = updateStorage { removeFollows() }
    fun clearReadingPositions() = updateStorage { removeReadingPositions() }
    fun clearPaperPdfs() = updateStorage { removePdfs() }
    fun clearAppCache() = updateStorage { removeTemporaryMedia() }
    fun clearChats() = updateStorage { removeChats() }
    fun clearChatImages() = updateStorage { removeChats(imagesOnly = true) }
    fun deleteChat(chatId: String) = updateStorage { removeChats(chatId) }
    fun deleteDownloadedModelFile(modelId: String, fileName: String) =
        updateStorage { removeModelFile(modelId, fileName) }
    fun deletePartialDownload(item: PartialDownloadStorageItem) = updateStorage { removePartial(item) }
    fun deleteOrphanFile(path: String) = updateStorage { removeOrphan(path) }
    fun resetAppData() = updateStorage { reset() }

    fun consumeMessage() {
        _state.update { if (it is StorageUiState.Success) it.copy(message = null) else it }
    }

    private fun updateStorage(action: (suspend StorageData.() -> Unit)? = null) {
        val before = _state.value
        val previous = before as? StorageUiState.Success
        if (action != null && previous == null) return
        if (previous?.refreshing == true || previous?.actionInProgress != null) return
        val busy = previous?.copy(
            refreshing = action == null,
            actionInProgress = if (action != null) context.getString(R.string.storage_action_busy) else null,
            message = null
        ) ?: StorageUiState.Loading
        if (!running.compareAndSet(false, true)) return
        _state.value = busy
        viewModelScope.launch {
            val next = try {
                withContext(Dispatchers.IO) { perform(action, previous) }
            } finally {
                running.set(false)
            }
            _state.value = next
        }
    }

    private suspend fun perform(
        action: (suspend StorageData.() -> Unit)?,
        previous: StorageUiState.Success?
    ): StorageUiState = storage.operations.withLock {
        // A confirmed mutation must finish even if the user leaves the screen.
        val outcome = if (action != null) withContext(NonCancellable) {
            try {
                storage.action()
                R.string.storage_action_done
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (busy: StorageUnavailable) {
                busy.reason
            } catch (_: Exception) {
                R.string.storage_action_failed
            }
        } else null
        try {
            StorageUiState.Success(storage.scan(), message = outcome?.let { context.getString(it) })
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            if (previous == null) StorageUiState.Error(context.getString(R.string.storage_scan_failed))
            else {
                val stale = context.getString(R.string.storage_refresh_failed)
                val error = outcome?.takeUnless { it == R.string.storage_action_done }
                previous.copy(message = if (error == null) stale else context.getString(error) + " " + stale)
            }
        }
    }
}
