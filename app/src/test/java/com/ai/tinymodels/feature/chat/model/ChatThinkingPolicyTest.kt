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
    fun `standalone voice mode forces answer only even when settings ask for thinking`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.ANSWER_ONLY,
            settings = AppSettings(thinkingMode = ThinkingMode.THINKING),
            voiceSession = VoiceSession.STANDALONE
        )

        assertEquals(ThinkingMode.ANSWER_ONLY, state.thinkingMode)
        assertFalse(state.rebuildSession)
    }

    @Test
    fun `entering standalone voice mode rebuilds a thinking session as answer only`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.THINKING,
            settings = AppSettings(thinkingMode = ThinkingMode.THINKING),
            voiceSession = VoiceSession.STANDALONE
        )

        assertEquals(ThinkingMode.ANSWER_ONLY, state.thinkingMode)
        assertTrue(state.rebuildSession)
    }

    @Test
    fun `leaving standalone voice mode restores the thinking setting`() {
        val state = ChatThinkingPolicy.resolve(
            previousMode = ThinkingMode.ANSWER_ONLY,
            settings = AppSettings(thinkingMode = ThinkingMode.THINKING),
            voiceSession = VoiceSession.NONE
        )

        assertEquals(ThinkingMode.THINKING, state.thinkingMode)
        assertTrue(state.rebuildSession)
    }

    @Test
    fun `shared room voice keeps the selected mode across unrelated settings emissions`() {
        for (mode in ThinkingMode.entries) {
            val state = ChatThinkingPolicy.resolve(
                previousMode = mode,
                settings = AppSettings(showThinking = false, thinkingMode = mode),
                voiceSession = VoiceSession.SHARED_ROOM
            )
            assertEquals(mode, state.thinkingMode)
            assertFalse(state.showThinking)
            assertFalse(state.rebuildSession)
        }
    }

    @Test
    fun `room choice and visibility are independent across defaults and all voice surfaces`() {
        for (default in ThinkingMode.entries) {
            for (choice in listOf(null, ThinkingMode.THINKING, ThinkingMode.ANSWER_ONLY)) {
                for (surface in VoiceSession.entries) {
                    for (show in listOf(true, false)) {
                        val state = ChatThinkingPolicy.resolve(
                            previousMode = ThinkingMode.ANSWER_ONLY,
                            settings = AppSettings(thinkingMode = default, showThinking = show),
                            voiceSession = surface,
                            roomOverride = choice
                        )
                        val expected = if (surface == VoiceSession.STANDALONE) ThinkingMode.ANSWER_ONLY
                            else choice ?: default
                        assertEquals(expected, state.thinkingMode)
                        assertEquals(show, state.showThinking)
                        assertEquals(expected == ThinkingMode.THINKING, state.rebuildSession)
                    }
                }
            }
        }
    }
}
