package com.ai.tinymodels.feature.chat.model

import androidx.compose.runtime.Immutable

/** What goes with a prompt: a photo (a saved path or a picked content address) and documents from the library. */
@Immutable
data class PromptFiles(val photo: String? = null, val documentIds: List<String> = emptyList()) {
    val isEmpty: Boolean get() = photo == null && documentIds.isEmpty()
}

/** A sent prompt that is being changed. The message box keeps its own draft and files. */
@Immutable
data class PromptEdit(
    val messageId: String,
    val text: String,
    val original: PromptFiles,
    /** The answer and everything after it. Replacing the prompt deletes them. */
    val laterMessages: List<String>,
    val files: PromptFiles = original
) {
    val offersChoice: Boolean get() = laterMessages.isNotEmpty()

    fun canAsk(newText: String, vision: Boolean): Boolean =
        (newText.isNotBlank() || !files.isEmpty) && (files.photo == null || vision) &&
            (newText.trim() != text.trim() || files != original)

    /** The messages the user agreed to delete, or null to ask in a new chat. */
    fun confirmed(replace: Boolean): List<String>? = laterMessages.takeIf { replace || !offersChoice }
}
