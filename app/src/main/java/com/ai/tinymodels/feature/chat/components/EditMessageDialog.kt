package com.ai.tinymodels.feature.chat.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** An in-place confirmation is valid only for the suffix shown to the user. */
@Composable
fun EditMessageDialog(
    originalText: String,
    laterMessages: List<String>,
    onConfirm: (String, List<String>?) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(originalText) { mutableStateOf(originalText) }
    var inPlace by remember(laterMessages) { mutableStateOf(false) }
    EditPromptDialog(
        text = text, onTextChange = { text = it },
        removalCount = laterMessages.size, inPlace = inPlace, onChooseInPlace = { inPlace = it },
        enabled = text.isNotBlank() && text.trim() != originalText.trim(),
        onConfirm = { onConfirm(text.trim(), laterMessages.takeIf { inPlace }) },
        onDismiss = onDismiss
    )
}
