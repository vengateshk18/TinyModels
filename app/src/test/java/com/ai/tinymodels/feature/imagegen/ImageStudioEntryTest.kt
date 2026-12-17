package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageStudioEntryTest {
    private fun feature(path: String) = File("src/main/java/com/ai/tinymodels/feature", path).readText()

    @Test fun studioIsReachableFromHomeModelsAndTheChatComposer() {
        val nav = feature("navigation/TinyModelsApp.kt")
        assertTrue(nav.contains("composable(Routes.IMAGE_STUDIO)"))
        assertTrue(nav.contains("composable(Routes.IMAGE_STUDIO_IN_CHAT)"))
        assertTrue(nav.contains("composable(Routes.IMAGE_GALLERY)"))
        assertTrue(feature("home/FirstTimeHome.kt").contains("ImageStudioEntryCard"))
        assertTrue(feature("home/DashboardHome.kt").contains("ImageStudioEntryCard"))
        assertTrue(feature("models/screens/ModelsTabScreen.kt").contains("onOpenImageModels"))
        assertTrue(feature("chat/components/ChatInputBar.kt").contains("onOpenImageStudio"))
    }
}
