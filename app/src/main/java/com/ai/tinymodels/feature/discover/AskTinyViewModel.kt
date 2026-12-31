package com.ai.tinymodels.feature.discover

import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update
import kotlin.coroutines.cancellation.CancellationException
import com.ai.tinymodels.feature.documents.message
import com.ai.tinymodels.domain.documents.UnreadableDocument
import com.ai.tinymodels.data.discover.ArticleBlocks
import com.ai.tinymodels.R
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.ViewModel
import com.ai.tinymodels.data.discover.ArticleBlock
import com.ai.tinymodels.data.documents.DocumentLibrary
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class AskState(
    val working: Boolean = false,
    /** Download progress from 0 to 1, or null while it is not known. */
    val progress: Float? = null,
    /** The document to open in a chat. */
    val document: String? = null,
    val error: Int? = null
)

/** Puts a paper or a post into the library, so Tiny can answer questions about it in a chat. */
@HiltViewModel
internal class AskTinyViewModel @Inject constructor(private val library: DocumentLibrary) : ViewModel() {
    private val _state = MutableStateFlow(AskState())
    val state = _state.asStateFlow()

    fun aboutPaper(title: String, pdf: suspend (onProgress: (Float?) -> Unit) -> File) =
        prepare { library.add(pdf { progress -> _state.update { it.copy(progress = progress) } }, fileName(title, "pdf")) }

    fun aboutPost(title: String, blocks: List<ArticleBlock>) =
        prepare { library.addText(fileName(title, "md"), ArticleBlocks.toText(title, blocks)) }

    /** The chat is open, or the message was read. */
    fun opened() = _state.update { AskState(working = it.working, progress = it.progress) }

    private fun prepare(add: suspend () -> String) {
        if (_state.value.working) return
        _state.value = AskState(working = true)
        viewModelScope.launch {
            _state.value = try {
                AskState(document = add())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: UnreadableDocument) {
                AskState(error = failure.problem.message)
            } catch (_: Exception) {
                AskState(error = R.string.reader_ask_error)
            }
        }
    }

    private fun fileName(title: String, ending: String) = title.replace(Regex("[/\\\\\\p{Cntrl}]"), "-").trim().take(120) + "." + ending
}
