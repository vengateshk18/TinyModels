package com.ai.tinymodels.core.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatAndGameAdPolicyTest {
    @Test fun idleChatWithMessagesCanShowABanner() {
        assertTrue(chatBannerEligible(true, true, false, false, false, false))
    }

    @Test fun chatCollapsesWhenAnyBlockerApplies() {
        assertFalse(chatBannerEligible(false, true, false, false, false, false))
        assertFalse(chatBannerEligible(true, false, false, false, false, false))
        assertFalse(chatBannerEligible(true, true, true, false, false, false))
        assertFalse(chatBannerEligible(true, true, false, true, false, false))
        assertFalse(chatBannerEligible(true, true, false, false, true, false))
        assertFalse(chatBannerEligible(true, true, false, false, false, true))
    }

    private val day = 24 * 60 * 60 * 1000L
    private val now = 5 * day

    @Test fun exitAdsNeedALaterSessionAndThreeMinutesButNoInstallWait() {
        assertTrue(InterstitialCadence.canShow(firstSession = false, now = now, lastShownAt = 0L))
        assertTrue(InterstitialCadence.canShow(firstSession = false, now = now, lastShownAt = now - 180_000L))
        assertFalse(InterstitialCadence.canShow(firstSession = false, now = now, lastShownAt = now - 179_999L))
        assertFalse(InterstitialCadence.canShow(firstSession = true, now = now, lastShownAt = 0L))
    }

    @Test fun aGameExitAdWaitsForTwoMoreFinishedGames() {
        fun canShow(finished: Int, lastShown: Int) =
            InterstitialCadence.canShowAfterGame(false, now, finished, lastShown, lastShownAt = 0L)
        assertFalse(canShow(finished = 0, lastShown = 0))
        assertFalse(canShow(finished = 1, lastShown = 0))
        assertTrue(canShow(finished = 2, lastShown = 0))
        // A replayed second game is still owed its ad when the player finally leaves on the third.
        assertTrue(canShow(finished = 3, lastShown = 0))
        assertFalse(canShow(finished = 3, lastShown = 2))
        assertTrue(canShow(finished = 4, lastShown = 2))
        assertFalse(InterstitialCadence.canShowAfterGame(true, now, 2, 0, 0L))
        assertFalse(InterstitialCadence.canShowAfterGame(false, now, 2, 0, now - 1))
    }

    @Test fun serverStartOnlyHasEveryThirdOpportunityAndSharesTheImpressionGap() {
        var starts = 0
        val opportunities = (1..7).filter {
            starts = InterstitialCadence.nextServerStart(starts)
            InterstitialCadence.canShowAtServerStart(starts, now, 0L)
        }
        assertEquals(listOf(3, 6), opportunities)
        assertFalse(InterstitialCadence.canShowAtServerStart(3, now, now - 179_999L))
        assertTrue(InterstitialCadence.canShowAtServerStart(3, now, now - 180_000L))
    }

    @Test fun onlyReadingCountsAsABreakNotJustLookingInside() {
        assertFalse(hasRead(pagesSeen = 1, pageCount = 18))
        assertTrue(hasRead(pagesSeen = 3, pageCount = 18))
        assertTrue(hasRead(pagesSeen = 2, pageCount = 2))
        assertFalse(hasRead(pagesSeen = 0, pageCount = 0))
    }
}
