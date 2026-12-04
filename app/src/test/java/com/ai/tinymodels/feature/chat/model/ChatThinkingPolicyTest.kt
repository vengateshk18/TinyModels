package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.ThinkingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the two independent thinking switches: one for showing reasoning,
 * one for asking the model to reason. Only the latter rebuilds the session.
 */
class ChatThinkingPolicyTest {

    @Test
    fun `show thinking comes from settings`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.ANSWER_ONLY,
            settings = AppSettings(showThinking = false, thinkingMode = ThinkingMode.ANSWER_ONLY)
        )

        assertFalse(state.showThinking)
    }

    @Test
    fun `show thinking toggle alone does not rebuild the session`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.ANSWER_ONLY,
            settings = AppSettings(showThinking = true, thinkingMode = ThinkingMode.ANSWER_ONLY)
        )

        assertFalse(state.rebuildSession)
    }

    @Test
    fun `model thinking change rebuilds the session`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.ANSWER_ONLY,
            settings = AppSettings(showThinking = true, thinkingMode = ThinkingMode.THINKING)
        )

        assertTrue(state.rebuildSession)
    }

    @Test
    fun `voice mode forces answer only even when settings ask for thinking`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.ANSWER_ONLY,
            settings = AppSettings(thinkingMode = ThinkingMode.THINKING),
            voiceModeActive = true
        )

        assertEquals(ThinkingMode.ANSWER_ONLY, state.thinkingMode)
        assertFalse(state.rebuildSession)
    }

    @Test
    fun `entering voice mode rebuilds a thinking session as answer only`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.THINKING,
            settings = AppSettings(thinkingMode = ThinkingMode.THINKING),
            voiceModeActive = true
        )

        assertEquals(ThinkingMode.ANSWER_ONLY, state.thinkingMode)
        assertTrue(state.rebuildSession)
    }

    @Test
    fun `leaving voice mode restores the thinking setting`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.ANSWER_ONLY,
            settings = AppSettings(thinkingMode = ThinkingMode.THINKING),
            voiceModeActive = false
        )

        assertEquals(ThinkingMode.THINKING, state.thinkingMode)
        assertTrue(state.rebuildSession)
    }
}
