package com.ai.tinymodels.core.ads

internal fun chatBannerEligible(
    online: Boolean,
    hasMessages: Boolean,
    generating: Boolean,
    keyboardOpen: Boolean,
    voiceActive: Boolean,
    obstructed: Boolean,
): Boolean = online && hasMessages && !generating && !keyboardOpen && !voiceActive && !obstructed

/** Three pages, or all of a shorter paper, count as having read. Just looking inside does not. */
internal fun hasRead(pagesSeen: Int, pageCount: Int): Boolean = pageCount > 0 && pagesSeen >= minOf(3, pageCount)

/** Pacing shared by every full-screen ad. */
internal object InterstitialCadence {
    private const val IMPRESSION_GAP_MS = 3 * 60 * 1000L
    private const val GAMES_PER_AD = 2
    private const val SERVER_START_INTERVAL = 3

    fun canShow(firstSession: Boolean, now: Long, lastShownAt: Long): Boolean =
        !firstSession && cooldownElapsed(now, lastShownAt)

    /** Counts games since the last game ad, so replaying past the second game does not lose the turn. */
    fun canShowAfterGame(
        firstSession: Boolean,
        now: Long,
        finishedOrdinal: Int,
        lastShownOrdinal: Int,
        lastShownAt: Long,
    ): Boolean = finishedOrdinal - lastShownOrdinal >= GAMES_PER_AD && canShow(firstSession, now, lastShownAt)

    fun nextServerStart(previous: Int): Int = previous % SERVER_START_INTERVAL + 1

    fun canShowAtServerStart(start: Int, now: Long, lastShownAt: Long): Boolean =
        start == SERVER_START_INTERVAL && cooldownElapsed(now, lastShownAt)

    private fun cooldownElapsed(now: Long, lastShownAt: Long): Boolean =
        lastShownAt == 0L || now - lastShownAt >= IMPRESSION_GAP_MS
}
