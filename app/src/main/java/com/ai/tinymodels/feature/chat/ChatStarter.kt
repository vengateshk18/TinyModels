package com.ai.tinymodels.feature.chat

import androidx.compose.runtime.MutableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

internal fun MutableState<TextFieldValue>.insertStarter(starter: String) {
    value = TextFieldValue(starter, TextRange(starter.length))
}
