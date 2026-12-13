package com.ai.tinymodels.feature.chat

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatDictationTest {
    @Test fun turnsSpeechIntoAnEditableDraftWithCursorAtTheEnd() {
        assertEquals(TextFieldValue("Hello world", TextRange(11)), TextFieldValue().withDictation("  Hello world  "))
    }

    @Test fun appendsToTypedTextWithoutLosingItAndEndsImeComposition() {
        val draft = TextFieldValue("Question: ", TextRange(2), TextRange(0, 5))
        assertEquals(TextFieldValue("Question: what now?", TextRange(19)), draft.withDictation("what now?"))
        assertEquals("Hello again", TextFieldValue("Hello").withDictation("again").text)
    }

    @Test fun preservesLineBreaksAndIgnoresBlankRecognition() {
        val draft = TextFieldValue("List:\n")
        assertEquals("List:\nfirst item", draft.withDictation("first item").text)
        assertEquals(draft, draft.withDictation("  "))
    }
}
