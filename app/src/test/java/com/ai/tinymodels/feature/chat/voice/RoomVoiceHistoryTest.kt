package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.feature.chat.model.UiChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomVoiceHistoryTest {
    private val history = listOf(
        UiChatMessage("text-user", isUser = true, text = "Remember this"),
        UiChatMessage("text-answer", isUser = false, text = "Not for playback"),
        UiChatMessage("voice-user", isUser = true, text = "What did I say?"),
        UiChatMessage("voice-answer", isUser = false, text = "You said remember this")
    )

    @Test fun roomModeDoesNotPlayOldChatUntilARealVoiceTurn() {
        assertTrue(voicePresentationMessages(history, true, false, null).isEmpty())
        assertEquals(history.takeLast(2), voicePresentationMessages(history, true, true, "text-answer"))
    }

    @Test fun aNewRoomCanPresentItsFirstVoiceReplyAndStandaloneKeepsExistingBehavior() {
        assertEquals(history, voicePresentationMessages(history, true, true, null))
        assertEquals(history, voicePresentationMessages(history, false, false, "text-answer"))
        assertTrue(voicePresentationMessages(history, true, true, "missing").isEmpty())
    }
}
