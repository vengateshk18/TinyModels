package com.ai.tinymodels.feature.documents

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.documents.DocumentLibrary
import com.ai.tinymodels.data.documents.LibraryDocument
import com.ai.tinymodels.data.documents.PassageView
import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.DocumentSource
import com.ai.tinymodels.domain.documents.UnreadableDocument
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The library on its own, outside of any chat. */
@HiltViewModel
internal class DocumentsViewModel @Inject constructor(private val library: DocumentLibrary) : ViewModel() {
    /** Null until the first read, so the empty screen never flashes. */
    val documents: StateFlow<List<LibraryDocument>?> =
        library.documents.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val searchModel: StateFlow<AddOnState?> =
        library.searchModel.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _reading = MutableStateFlow(false)
    val reading = _reading.asStateFlow()
    private val _problem = MutableStateFlow<DocumentProblem?>(null)
    val problem = _problem.asStateFlow()

    fun add(uri: Uri) {
        if (!_reading.compareAndSet(false, true)) return
        _problem.value = null
        viewModelScope.launch {
            try {
                library.add(uri)
            } catch (failure: UnreadableDocument) {
                _problem.value = failure.problem
            } finally {
                _reading.value = false
            }
        }
    }

    fun problemShown() { _problem.value = null }
    fun delete(id: String) = viewModelScope.launch { library.delete(id) }
    fun download() = viewModelScope.launch { library.downloadSearchModel() }
    fun discardDownload() { viewModelScope.launch { library.discardSearchModel() } }
    fun cancelDownload() = library.cancelSearchModel()

    suspend fun passages(target: DocumentSource.Target): List<PassageView> = library.around(target.documentId, target.position)
}
