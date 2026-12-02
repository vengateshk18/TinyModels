package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.ThinkingMode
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
}
