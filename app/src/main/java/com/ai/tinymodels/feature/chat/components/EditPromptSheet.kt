package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.data.documents.LibraryDocument
import com.ai.tinymodels.domain.documents.DocumentFormat
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.feature.chat.model.PromptEdit
import com.ai.tinymodels.feature.chat.model.PromptFiles
import com.ai.tinymodels.feature.documents.FileCard
import java.io.File

/** Changes a sent prompt: its words, its photo and its files. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditPromptSheet(
    edit: PromptEdit,
    documents: List<LibraryDocument>,
    reading: Boolean,
    supportsVision: Boolean,
    ready: Boolean,
    onAddFile: () -> Unit,
    onAddPhoto: () -> Unit,
    onRemoveFile: (String) -> Unit,
    onRemovePhoto: () -> Unit,
    onAsk: (String, List<String>?) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentWindowInsets = { WindowInsets(0) },
        modifier = Modifier.bottomSheetTopSafePadding()
    ) {
        EditPromptContent(edit, documents, reading, supportsVision, ready, onAddFile, onAddPhoto, onRemoveFile, onRemovePhoto, onAsk, onDismiss)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditPromptContent(
    edit: PromptEdit,
    documents: List<LibraryDocument>,
    reading: Boolean,
    supportsVision: Boolean,
    ready: Boolean,
    onAddFile: () -> Unit,
    onAddPhoto: () -> Unit,
    onRemoveFile: (String) -> Unit,
    onRemovePhoto: () -> Unit,
    onAsk: (String, List<String>?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var text by rememberSaveable(edit.messageId) { mutableStateOf(edit.text) }
    var replace by rememberSaveable(edit.messageId) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(stringResource(R.string.chat_edit_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 6, shape = RoundedCornerShape(18.dp),
            placeholder = { Text(stringResource(R.string.chat_edit_placeholder)) }
        )

        Text(stringResource(R.string.chat_edit_files), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.primary)
        // A new photo is a content address, a sent one is a file of the app.
        edit.files.photo?.let { photo ->
            PhotoPreviewRow(if (photo.startsWith("/")) File(photo).toUri() else photo.toUri(), supportsVision, onRemovePhoto)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            documents.forEach { document -> FileCard(document) { onRemoveFile(document.id) } }
            AssistChip(
                onAddFile, { Text(stringResource(if (reading) R.string.documents_reading else R.string.documents_add)) }, enabled = !reading,
                leadingIcon = {
                    if (reading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Outlined.AttachFile, null, Modifier.size(18.dp))
                }
            )
            if (supportsVision) AssistChip(
                onAddPhoto, { Text(stringResource(if (edit.files.photo == null) R.string.chat_edit_add_photo else R.string.chat_edit_change_photo)) },
                leadingIcon = { Icon(Icons.Outlined.Image, null, Modifier.size(18.dp)) }
            )
        }

        if (edit.offersChoice) {
            Text(stringResource(R.string.chat_edit_where), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.primary)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditChoice(!replace, Icons.Outlined.AddComment, stringResource(R.string.chat_edit_new), stringResource(R.string.chat_edit_body)) { replace = false }
                EditChoice(replace, Icons.Outlined.Restore, stringResource(R.string.chat_edit_in_place),
                    stringResource(R.string.chat_edit_count, edit.laterMessages.size), warning = true) { replace = true }
            }
        }

        val deletes = edit.offersChoice && replace
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Button(
                { onAsk(text.trim(), edit.confirmed(replace)) }, Modifier.fillMaxWidth().heightIn(min = 52.dp),
                enabled = ready && !reading && edit.canAsk(text, supportsVision),
                colors = if (deletes) ButtonDefaults.buttonColors(colors.error, colors.onError) else ButtonDefaults.buttonColors()
            ) {
                val action = when {
                    deletes -> R.string.chat_edit_remove
                    edit.offersChoice -> R.string.chat_edit_new
                    else -> R.string.chat_edit_save_send
                }
                Text(stringResource(action), textAlign = TextAlign.Center)
            }
            TextButton(onDismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.common_cancel)) }
        }
    }
}

@Composable
private fun EditChoice(selected: Boolean, icon: ImageVector, label: String, detail: String, warning: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val edge = if (warning) colors.error else colors.primary
    Surface(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick), shape = RoundedCornerShape(18.dp),
        color = if (selected) colors.surfaceContainerHighest else colors.surfaceContainer,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) edge else colors.outlineVariant)
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (selected) edge else colors.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = if (warning && selected) colors.error else colors.onSurfaceVariant)
            }
            RadioButton(selected, null)
        }
    }
}

@Preview(widthDp = 360, heightDp = 720)
@Preview(widthDp = 320, heightDp = 900, fontScale = 1.5f, locale = "de")
@Composable
private fun EditPromptPreview() = TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        EditPromptContent(
            PromptEdit("q", "How long is the notice period?", PromptFiles(null, listOf("d")), listOf("a", "b", "c")),
            listOf(LibraryDocument("d", "Lease agreement 2026.pdf", DocumentFormat.PDF, 1, 1, 0, 1)),
            reading = false, supportsVision = true, ready = true, {}, {}, {}, {}, { _, _ -> }, {}
        )
    }
}
