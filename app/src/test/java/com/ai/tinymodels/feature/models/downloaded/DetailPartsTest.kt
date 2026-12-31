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

    @Test fun theAdComesFirstAndNotBesideTheButtonsOnWideScreens() {
        assertEquals(DetailPart.AD, detailColumns(false).single().first())
        val side = detailColumns(true).first { DetailPart.AD in it }
        assertEquals(DetailPart.AD, side.first())
        assertTrue(DetailPart.HEAD !in side)
        for (page in listOf("models/screens/DownloadedFileDetailScreen", "imagegen/DownloadedImageModelDetailScreen", "models/downloaded/EssentialDetailScreen"))
            assertTrue(page, "TopAd(AdPlacement." in java.io.File("src/main/java/com/ai/tinymodels/feature/$page.kt").readText())
    }

    @Test fun anEmptyAdSlotLeavesNoGapInTheList() {
        val list = java.io.File("src/main/java/com/ai/tinymodels/feature/models/downloaded/LibraryScreen.kt").readText()
        val grid = list.substringAfter("LazyVerticalGrid(\n").substringBefore(") {")
        assertTrue("cells bring their own gap", "verticalArrangement" !in grid)
    }
}
