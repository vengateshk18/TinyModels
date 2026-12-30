package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageDownloadedEntryTest {
    @Test fun bothDownloadedSurfacesOpenDetailsBeforeGeneration() {
        val feature = File("src/main/java/com/ai/tinymodels/feature")
        for (screen in listOf("DownloadedModelsScreen.kt", "ModelsTabScreen.kt")) {
            val code = File(feature, "models/screens/$screen").readText()
            assertTrue("$screen shows the shared list", code.contains("DownloadedLibraryContent("))
            assertTrue("$screen opens the page of a picture model", Regex("""[rR]outes\.picture""").containsMatchIn(code))
        }
        val nav = File(feature, "navigation/TinyModelsApp.kt").readText()
        assertTrue(nav.contains("route = Routes.DOWNLOADED_IMAGE_MODEL_DETAIL"))
        assertTrue(nav.contains("Routes.downloadedImageModelDetail(id)"))
        assertTrue(nav.contains("route = Routes.IMAGE_STUDIO_WITH_MODEL"))
        assertTrue(nav.contains("preferredModelId = preferred"))
    }

    @Test fun everyDownloadedModelSaysWhetherItMakesTextOrImages() {
        val feature = File("src/main/java/com/ai/tinymodels/feature/models/downloaded")
        val cards = File(feature, "LibraryCards.kt").readText()
        assertTrue(cards.contains("R.string.models_segment_chat"))
        assertTrue(cards.contains("R.string.server_ability_images"))
        val list = File(feature, "LibraryScreen.kt").readText()
        assertTrue(list.contains("R.string.library_group_text"))
        assertTrue(list.contains("R.string.image_entry_models"))
    }
}
