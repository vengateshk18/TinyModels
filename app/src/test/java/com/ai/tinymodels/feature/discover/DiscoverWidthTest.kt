package com.ai.tinymodels.feature.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoverWidthTest {
    @Test fun landscapeUsesTheAvailableWidthForAllReadingSurfaces() {
        for (surface in DiscoverWidth.entries) {
            assertNull(surface.name, surface.limitDp(landscape = true))
        }
    }

    @Test fun portraitKeepsExistingReadingWidths() {
        assertEquals(760, DiscoverWidth.FeedAndDetail.limitDp(landscape = false))
        assertEquals(720, DiscoverWidth.BlogReader.limitDp(landscape = false))
        assertEquals(840, DiscoverWidth.PaperReader.limitDp(landscape = false))
    }
}
