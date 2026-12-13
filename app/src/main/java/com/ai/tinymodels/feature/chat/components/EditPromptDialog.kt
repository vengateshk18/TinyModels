package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode

@Composable
internal fun EditPromptDialog(
    text: String,
    onTextChange: (String) -> Unit,
    removalCount: Int,
    inPlace: Boolean,
    onChooseInPlace: (Boolean) -> Unit,
    enabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val destructive = inPlace && removalCount > 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_edit_title)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = text, onValueChange = onTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2, maxLines = 5,
                    placeholder = { Text(stringResource(R.string.chat_edit_placeholder)) }
                )
                Column(Modifier.padding(top = 12.dp).selectableGroup()) {
                    EditChoice(
                        selected = !inPlace,
                        label = stringResource(R.string.chat_edit_new),
                        detail = stringResource(R.string.chat_edit_body),
                        onClick = { onChooseInPlace(false) }
                    )
                    EditChoice(
                        selected = inPlace,
                        label = stringResource(R.string.chat_edit_in_place),
                        detail = stringResource(R.string.chat_edit_count, removalCount),
                        warning = destructive,
                        onClick = { onChooseInPlace(true) }
                    )
                }
            }
        },
        confirmButton = {
            // Stack explicitly so a wrapping primary action never overlaps Cancel.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onConfirm,
                    enabled = enabled,
                    colors = if (destructive) ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ) else ButtonDefaults.buttonColors()
                ) {
                    val action = when {
                        !inPlace -> R.string.chat_edit_new
                        destructive -> R.string.chat_edit_remove
                        else -> R.string.chat_edit_save_send
                    }
                    Text(stringResource(action), textAlign = TextAlign.Center)
                }
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = onDismiss) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        }
    )
}

@Composable
private fun EditChoice(
    selected: Boolean,
    label: String,
    detail: String,
    warning: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(widthDp = 320, heightDp = 660, fontScale = 1.5f)
@Composable
private fun ChatEditLargeTextPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) {
        EditPromptDialog(
            text = "Plan a day trip by train", onTextChange = {},
            removalCount = 3, inPlace = false, onChooseInPlace = {},
            enabled = true, onConfirm = {}, onDismiss = {}
        )
    }
}
