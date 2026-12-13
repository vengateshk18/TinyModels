package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.data.discover.DiscoverFeed
import org.junit.Assert.assertEquals
import org.junit.Test

class DiscoverDetailAdsTest {
    @Test fun `paper detail has both paper slots even without preview or resources`() {
        assertEquals(AdPlacement.PaperFirst to AdPlacement.PaperSecond, detailAds(DiscoverFeed.PAPERS))
    }

    @Test fun `blog detail gets two blog placements independent of reader length`() {
        assertEquals(AdPlacement.BlogFirst to AdPlacement.BlogSecond, detailAds(DiscoverFeed.BLOG))
    }
}
