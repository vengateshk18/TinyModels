package com.ai.tinymodels.feature.documents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.feature.chat.model.ChatEvent
import com.ai.tinymodels.feature.chat.model.ChatUiState

/** Files for the next prompt, from the phone or the library, and the ones this chat already answers from. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatDocumentsSheet(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    onPickFile: () -> Unit,
    onDismiss: () -> Unit,
    library: DocumentsViewModel = hiltViewModel()
) {
    val all by library.documents.collectAsStateWithLifecycle()
    val used = (state.documents + state.draftDocuments).map { it.id }.toSet()
    val others = all.orEmpty().filter { it.id !in used }
    val learning = state.documentSearchModel == AddOnState.Ready
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentWindowInsets = { WindowInsets(0) },
        modifier = Modifier.bottomSheetTopSafePadding()
    ) {
        LazyColumn(
            Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item("title") {
                Text(stringResource(R.string.documents_title), Modifier.fillMaxWidth().semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (used.isEmpty() && others.isEmpty()) item("empty") { DocumentsIntro(Modifier.padding(vertical = 8.dp)) }
            item("add") { AddFileButton(state.readingDocument, onPickFile) }
            if (state.draftDocuments.isNotEmpty()) {
                item("next") { Heading(R.string.documents_next) }
                items(state.draftDocuments, key = { "next-" + it.id }) { document ->
                    DocumentRow(document, Modifier.animateItem(), learning) {
                        IconButton({ onEvent(ChatEvent.RemoveDraftDocument(document.id)) }) {
                            Icon(Icons.Filled.Close, stringResource(R.string.documents_remove, document.name))
                        }
                    }
                }
            }
            if (state.documents.isNotEmpty()) {
                item("in-chat") { Heading(R.string.documents_in_chat) }
                items(state.documents, key = { "used-" + it.id }) { document ->
                    DocumentRow(document, Modifier.animateItem(), learning) {
                        IconButton({ onEvent(ChatEvent.DetachDocument(document.id)) }) {
                            Icon(Icons.Filled.Close, stringResource(R.string.documents_detach, document.name))
                        }
                    }
                }
            }
            if (used.isNotEmpty() || others.isNotEmpty()) item("model") {
                SearchModelCard(state.documentSearchModel, { onEvent(ChatEvent.DownloadDocumentSearch) }, library::cancelDownload, onDiscard = library::discardDownload)
            }
            if (others.isNotEmpty()) {
                item("library") { Heading(R.string.documents_library) }
                items(others, key = { "other-" + it.id }) { document ->
                    DocumentRow(document, Modifier.animateItem(), learning, onClick = { onEvent(ChatEvent.AttachDocument(document.id)) }) {
                        Icon(Icons.Filled.AddCircleOutline, null, Modifier.padding(12.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: Int) = Text(stringResource(text), Modifier.fillMaxWidth().padding(top = 6.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
internal fun AddFileButton(reading: Boolean, onPickFile: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Button(onPickFile, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !reading) {
            if (reading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.Filled.Add, null)
            Text(stringResource(if (reading) R.string.documents_reading else R.string.documents_add), Modifier.padding(start = 10.dp))
        }
        Text(stringResource(R.string.documents_add_hint), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What this is for, and that nothing leaves the phone. */
@Composable
internal fun DocumentsIntro(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReadingPages(Modifier.size(150.dp))
        Text(stringResource(R.string.documents_empty_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center)
        Text(stringResource(R.string.documents_empty_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
