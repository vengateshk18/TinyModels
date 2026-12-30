package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageStudioEntryTest {
    private fun feature(path: String) = File("src/main/java/com/ai/tinymodels/feature", path).readText()

    @Test fun studioIsReachableFromHomeAndTheChatComposer() {
        val nav = feature("navigation/TinyModelsApp.kt")
        assertTrue(nav.contains("composable(Routes.IMAGE_STUDIO)"))
        assertTrue(nav.contains("composable(Routes.IMAGE_STUDIO_IN_CHAT)"))
        assertTrue(nav.contains("composable(Routes.IMAGE_GALLERY)"))
        assertTrue(feature("home/FirstTimeHome.kt").contains("ModelKindSwitch(") && feature("home/FirstTimeHome.kt").contains("onCreateImage"))
        assertTrue(feature("home/DashboardHome.kt").contains("CreateImageCard("))
        assertTrue(feature("chat/components/ChatInputBar.kt").contains("onOpenImageStudio"))
    }

    @Test fun theModelsTabKeepsTheStudioPromoOffBrowseAndLinksToInstalledImageDetails() {
        val modelsTab = feature("models/screens/ModelsTabScreen.kt")
        assertFalse(modelsTab.contains("ImageStudioEntryCard"))
        assertFalse(modelsTab.contains("onOpenImageModels"))
        assertTrue(modelsTab.contains("onPicture = downloadedRoutes.picture"))

        val callSite = callSite(feature("navigation/TinyModelsApp.kt"), "ModelsTabScreen(")
        assertFalse(callSite.contains("onOpenImageModels"))
        assertTrue(callSite.contains("downloadedRoutes = downloadedRoutes"))
    }

    /** The argument list of the first call to [call], up to its matching parenthesis. */
    private fun callSite(code: String, call: String): String {
        val start = code.indexOf(call)
        assertTrue("$call is called", start >= 0)
        var depth = 0
        for (i in start + call.length - 1 until code.length) {
            when (code[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return code.substring(start, i + 1)
            }
        }
        return code.substring(start)
    }
}
