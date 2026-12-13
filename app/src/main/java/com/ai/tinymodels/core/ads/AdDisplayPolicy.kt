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
        (lastShownAt == 0L || now - lastShownAt >= IMPRESSION_GAP_MS)
}
