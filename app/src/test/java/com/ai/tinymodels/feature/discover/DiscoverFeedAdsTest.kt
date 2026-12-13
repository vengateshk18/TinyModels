package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.data.discover.DiscoverFeed
import org.junit.Assert.assertEquals
import org.junit.Test

class DiscoverFeedAdsTest {
    @Test fun bothFeedsCountOnlyVisibleEntriesAndContinueAcrossPages() {
        for (feed in DiscoverFeed.entries) {
            fun positions(size: Int) = (0 until size).mapNotNull { index ->
                discoverFeedAdAfter(feed, index)?.let { index + 1 }
            }
            assertEquals(emptyList<Int>(), positions(2))
            assertEquals(listOf(3), positions(3))
            assertEquals(listOf(3, 6), positions(8))
            assertEquals(listOf(3, 6, 9, 12), positions(12))
        }
    }

    @Test fun papersAndBlogsUseSeparateListUnitsNotDetailPlacements() {
        assertEquals("PapersList", discoverFeedAdAfter(DiscoverFeed.PAPERS, 2)?.name)
        assertEquals("BlogsList", discoverFeedAdAfter(DiscoverFeed.BLOG, 5)?.name)
    }
}
