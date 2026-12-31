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
        assertEquals(840, DiscoverWidth.PaperReader.limitDp(landscape = false))
    }
}
