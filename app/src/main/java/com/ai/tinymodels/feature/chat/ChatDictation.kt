package com.ai.tinymodels.feature.chat

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Dictation adds to a draft. It never sends or replaces what the user typed. */
internal fun TextFieldValue.withDictation(transcript: String): TextFieldValue {
    val words = transcript.trim()
    if (words.isEmpty()) return this
    val separator = if (text.isEmpty() || text.last().isWhitespace()) "" else " "
    val updated = text + separator + words
    return TextFieldValue(updated, TextRange(updated.length))
}
