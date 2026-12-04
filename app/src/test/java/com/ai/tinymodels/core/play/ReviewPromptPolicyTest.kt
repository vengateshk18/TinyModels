package com.ai.tinymodels.core.play

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the Play in-app review sheet is allowed to appear.
 *
 * The ask is a one-time courtesy: the first completed chat earns it, and after
 * that the app stays quiet for the cooldown instead of nagging on every reply.
 * Pure so the rule is pinned here rather than discovered on a device.
 */
class ReviewPromptPolicyTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_700_000_000_000L

    @Test
    fun `the first completed chat earns a review prompt`() {
        assertTrue(ReviewPromptPolicy.shouldPrompt(completions = 1, lastPromptedAtMs = 0L, nowMs = now))
    }

    @Test
    fun `no prompt before anything completed`() {
        assertFalse(ReviewPromptPolicy.shouldPrompt(completions = 0, lastPromptedAtMs = 0L, nowMs = now))
    }

    @Test
    fun `no repeat prompt while the cooldown is running`() {
        assertFalse(
            ReviewPromptPolicy.shouldPrompt(
                completions = 5,
                lastPromptedAtMs = now - day,
                nowMs = now
            )
        )
    }

    @Test
    fun `a prompt is allowed again once the cooldown has passed`() {
        assertTrue(
            ReviewPromptPolicy.shouldPrompt(
                completions = 9,
                lastPromptedAtMs = now - 91 * day,
                nowMs = now
            )
        )
    }

    @Test
    fun `the end of the cooldown is inclusive`() {
        assertTrue(
            ReviewPromptPolicy.shouldPrompt(
                completions = 2,
                lastPromptedAtMs = now - ReviewPromptPolicy.COOLDOWN_MS,
                nowMs = now
            )
        )
    }

    @Test
    fun `a backwards clock does not unlock a second prompt`() {
        assertFalse(
            ReviewPromptPolicy.shouldPrompt(
                completions = 3,
                lastPromptedAtMs = now + day,
                nowMs = now
            )
        )
    }

    @Test
    fun `the cooldown is thirty days`() {
        assertFalse(ReviewPromptPolicy.shouldPrompt(2, now - 29 * day, now))
        assertTrue(ReviewPromptPolicy.shouldPrompt(2, now - 31 * day, now))
    }
}
