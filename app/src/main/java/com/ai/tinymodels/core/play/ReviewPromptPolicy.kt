package com.ai.tinymodels.core.play

/**
 * When the Play in-app review sheet may be requested.
 *
 * Kept pure so the rule is pinned by unit tests ([ReviewPromptPolicyTest])
 * instead of being discovered on a device. The first successful chat earns the
 * ask; after that the app stays quiet for [COOLDOWN_MS] so a long session never
 * turns into a nag.
 */
object ReviewPromptPolicy {

    /**
     * How long to stay quiet after a prompt: 30 days. Play applies its own
     * hidden quota on top, so going much lower mostly just hits that.
     */
    const val COOLDOWN_MS = 30L * 24 * 60 * 60 * 1000

    /**
     * @param completions successful chat completions so far, including the one
     *   that just finished.
     * @param lastPromptedAtMs epoch millis of the last prompt, or 0 when the
     *   user has never been asked.
     * @param nowMs current epoch millis.
     */
    fun shouldPrompt(completions: Int, lastPromptedAtMs: Long, nowMs: Long): Boolean {
        if (completions < 1) return false
        if (lastPromptedAtMs <= 0L) return true
        val elapsed = nowMs - lastPromptedAtMs
        // A backwards clock must not unlock another ask.
        return elapsed >= COOLDOWN_MS
    }
}
