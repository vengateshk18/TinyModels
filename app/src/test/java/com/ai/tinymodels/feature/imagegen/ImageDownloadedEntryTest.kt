package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageDownloadedEntryTest {
    @Test fun onlyTheDownloadedModelsScreenShowsImageModelsAndCanOpenTheExactInstalledModel() {
        val feature = File("src/main/java/com/ai/tinymodels/feature")
        val downloaded = File(feature, "models/screens/DownloadedModelsScreen.kt").readText()
        assertTrue(downloaded.contains("DownloadedImageModelsSection("))
        val modelsTab = File(feature, "models/screens/ModelsTabScreen.kt").readText()
        assertFalse("The Models tab lists chat models only", modelsTab.contains("DownloadedImageModelsSection"))
        val nav = File(feature, "navigation/TinyModelsApp.kt").readText()
        assertTrue(nav.contains("route = Routes.IMAGE_STUDIO_WITH_MODEL"))
        assertTrue(nav.contains("preferredModelId = preferred"))
    }

    @Test fun everyDownloadedModelSaysWhetherItMakesTextOrImages() {
        val feature = File("src/main/java/com/ai/tinymodels/feature")
        for (screen in listOf("ModelsTabScreen.kt", "DownloadedModelsScreen.kt")) {
            val code = File(feature, "models/screens/" + screen).readText()
            assertTrue("$screen labels chat model files", code.contains("ModelKindChip(ModelKind.TEXT)"))
            assertTrue("$screen heads the chat model list", code.contains("DownloadedTextModelsHeader("))
        }
        val images = File(feature, "imagegen/DownloadedImageModelsSection.kt").readText()
        assertTrue(images.contains("ModelKindChip(ModelKind.IMAGE)"))
        assertTrue(images.contains("R.string.downloaded_image_models_hint"))
    }
}
