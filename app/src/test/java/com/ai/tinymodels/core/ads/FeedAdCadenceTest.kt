package com.ai.tinymodels.core.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FeedAdCadenceTest {
    private fun placedAfter(items: Int, interval: Int) =
        (0 until items).filter { feedAdFollows(it, interval) }.map { it + 1 }

    @Test fun papersAndBlogsPlaceAfterEveryThirdContentItem() {
        assertEquals(listOf(3, 6, 9), placedAfter(10, 3))
        assertEquals(listOf(3), placedAfter(3, 3))
    }

    @Test fun modelsKeepCadenceAcrossMoreResults() {
        assertEquals(listOf(4, 8, 12), placedAfter(13, 4))
        assertEquals(listOf(4, 8), placedAfter(8, 4))
        assertEquals(emptyList<Int>(), placedAfter(3, 4))
    }

    @Test fun invalidPositionsDoNotRequestAds() {
        assertFalse(feedAdFollows(-1, 3))
        assertFalse(feedAdFollows(4, 0))
    }
}
