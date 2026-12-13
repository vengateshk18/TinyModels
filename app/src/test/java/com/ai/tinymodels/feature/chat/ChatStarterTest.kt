package com.ai.tinymodels.feature.chat

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatStarterTest {
    @Test fun replacesEditedDraftAndClearsComposition() {
        val draft = mutableStateOf(TextFieldValue("My draft", TextRange(2), TextRange(0, 2)))
        draft.insertStarter("Quiz me")
        assertEquals(TextFieldValue("Quiz me", TextRange(7)), draft.value)
    }

    @Test fun repeatedSelectionReplacesTheEntirePreviousPrompt() {
        val draft = mutableStateOf(TextFieldValue())
        draft.insertStarter("One")
        draft.insertStarter("日本語 🦙")
        assertEquals(TextFieldValue("日本語 🦙", TextRange("日本語 🦙".length)), draft.value)
    }
}
