package com.ai.tinymodels.core.ads

internal fun chatBannerEligible(
    online: Boolean,
    hasMessages: Boolean,
    generating: Boolean,
    keyboardOpen: Boolean,
    voiceActive: Boolean,
    obstructed: Boolean,
): Boolean = online && hasMessages && !generating && !keyboardOpen && !voiceActive && !obstructed

internal object InterstitialCadence {
    private const val INSTALL_GRACE_MS = 3 * 24 * 60 * 60 * 1000L
    private const val IMPRESSION_GAP_MS = 3 * 60 * 1000L
    private const val SERVER_START_INTERVAL = 3

    fun canShow(
        firstSession: Boolean,
        installedAt: Long,
        now: Long,
        finishedOrdinal: Int,
        lastShownOrdinal: Int,
        lastShownAt: Long,
    ): Boolean = !firstSession &&
        installedAt > 0L && now - installedAt >= INSTALL_GRACE_MS &&
        finishedOrdinal > lastShownOrdinal && finishedOrdinal > 0 && finishedOrdinal % 3 == 0 &&
        cooldownElapsed(now, lastShownAt)

    fun nextServerStart(previous: Int): Int = previous % SERVER_START_INTERVAL + 1

    fun canShowAtServerStart(start: Int, now: Long, lastShownAt: Long): Boolean =
        start == SERVER_START_INTERVAL && cooldownElapsed(now, lastShownAt)

    private fun cooldownElapsed(now: Long, lastShownAt: Long): Boolean =
        lastShownAt == 0L || now - lastShownAt >= IMPRESSION_GAP_MS
}
