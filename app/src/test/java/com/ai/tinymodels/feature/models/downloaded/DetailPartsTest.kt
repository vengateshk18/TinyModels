package com.ai.tinymodels.feature.models.downloaded

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailPartsTest {
    @Test fun everyPartIsShownOnceInBothLayouts() {
        for (wide in listOf(false, true)) assertEquals(DetailPart.entries.toSet(), detailColumns(wide).flatten().also {
            assertEquals(it.size, it.toSet().size)
        }.toSet())
        assertEquals(1, detailColumns(false).size)
        assertEquals(2, detailColumns(true).size)
    }

    @Test fun theAdIsSeenEarlyButNeverNextToAButton() {
        val order = detailColumns(false).single()
        val ad = order.indexOf(DetailPart.AD)
        assertTrue("above the long lists", ad < order.indexOf(DetailPart.INFO))
        // HEAD holds the buttons; at least one card of facts keeps a finger away from the ad.
        assertTrue(ad - order.indexOf(DetailPart.HEAD) >= 2)
        val side = detailColumns(true).first { DetailPart.AD in it }
        assertTrue("on wide screens it is not in the column of the buttons", DetailPart.HEAD !in side)
    }

    @Test fun anEmptyAdSlotLeavesNoGapInTheList() {
        val list = java.io.File("src/main/java/com/ai/tinymodels/feature/models/downloaded/LibraryScreen.kt").readText()
        val grid = list.substringAfter("LazyVerticalGrid(\n").substringBefore(") {")
        assertTrue("cells bring their own gap", "verticalArrangement" !in grid)
    }
}
