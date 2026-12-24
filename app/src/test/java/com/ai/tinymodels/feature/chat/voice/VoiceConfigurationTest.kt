package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.ReplyPhase
import com.ai.tinymodels.feature.chat.model.ReplyStep
import com.ai.tinymodels.feature.chat.model.ReplyTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceConfigurationTest {
    @Test fun sessionOptInIsEffectiveOnlyIfGlobalSearchIsAvailable() {
        assertEquals(VoiceSearchControl(false, false), voiceSearchControl(false, true, false))
        assertEquals(VoiceSearchControl(false, true), voiceSearchControl(true, false, false))
        assertEquals(VoiceSearchControl(true, true), voiceSearchControl(true, true, false))
    }

    @Test fun runningTurnKeepsTheSettingVisibleWithoutAllowingChanges() {
        val control = voiceSearchControl(true, true, true)
        assertTrue(control.checked)
        assertFalse(control.enabled)
    }

    @Test fun waitingForServerWeightsIsAQueuedReplyBeforeItIsPreparing() {
        val queued = ChatUiState(
            model = ModelChipState.Loading, generation = GenerationState.GENERATING, serverQueued = true
        )
        assertEquals(R.string.chat_server_queued, voiceReplyLabel(queued, searching = false))
        assertEquals(null, voiceReplyLabel(queued.copy(serverQueued = false), searching = false))
    }

    @Test fun voiceUsesActualGenerationPhasesAndDoesNotCallPreparationThinking() {
        val state = ChatUiState(
            model = ModelChipState.Ready("model", "CPU"), generation = GenerationState.GENERATING
        )
        assertEquals(R.string.chat_activity_preparing, voiceReplyLabel(state, searching = false))
        assertEquals(R.string.insights_searching, voiceReplyLabel(state, searching = true))
        for ((step, label) in listOf(
            ReplyStep(ReplyPhase.SEARCHING, 0L, requestedUrl = "https://example.org") to R.string.chat_activity_opening,
            ReplyStep(ReplyPhase.THINKING, 0L) to R.string.chat_thinking_label,
            ReplyStep(ReplyPhase.RESPONDING, 0L) to R.string.chat_activity_responding
        )) {
            assertEquals(label, voiceReplyLabel(state.copy(replyTimeline = ReplyTimeline(0L, listOf(step))), false))
        }
    }
}
