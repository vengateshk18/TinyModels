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

    @Test fun thirdFinishedGameIsEligibleAtThreeDaysAndThreeMinutes() {
        assertTrue(InterstitialCadence.canShow(false, now - 3 * day, now, 3, 0, now - 180_000L))
    }

    @Test fun interstitialRequiresBothInstallAgeAndLaterSession() {
        assertFalse(InterstitialCadence.canShow(true, now - 3 * day, now, 3, 0, 0))
        assertFalse(InterstitialCadence.canShow(false, now - 3 * day + 1, now, 3, 0, 0))
        assertFalse(InterstitialCadence.canShow(false, 0, now, 3, 0, 0))
    }

    @Test fun interstitialNeverShowsTooOftenOrOnTheSameResult() {
        for (game in listOf(0, 1, 2, 4, 5)) {
            assertFalse(InterstitialCadence.canShow(false, day, now, game, 0, 0))
        }
        assertFalse(InterstitialCadence.canShow(false, day, now, 3, 0, now - 179_999L))
        assertFalse(InterstitialCadence.canShow(false, day, now, 3, 3, now - day))
        assertFalse(InterstitialCadence.canShow(false, day, now, 3, 6, now - day))
        assertTrue(InterstitialCadence.canShow(false, day, now, 6, 3, now - day))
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
}
