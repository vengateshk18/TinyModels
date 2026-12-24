package com.ai.tinymodels.feature.navigation

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerGuideNavigationTest {
    private val source = File("src/main/java/com/ai/tinymodels/feature/navigation/TinyModelsApp.kt").readText()

    @Test fun guideOpensClientSetupOnTheExistingServerEntry() {
        val guide = source.substringAfter("composable(Routes.SERVER_GUIDE)").substringBefore("composable(Routes.BENCHMARK)")
        assertTrue(guide.contains("onOpenClientSetup ="))
        assertTrue(guide.contains("navController.previousBackStackEntry"))
        assertTrue(guide.contains("Routes.APP_SERVER_WITH_PREF"))
        assertTrue(guide.contains("set(SERVER_OPEN_CLIENT_SETUP, true)"))
        assertTrue(guide.contains("navController.popBackStack()"))
        assertFalse(guide.contains("navigate(Routes.APP_SERVER"))
    }

    @Test fun detailConsumesTheOneTimeGuideRequest() {
        val detail = source.substringAfter("route = Routes.APP_SERVER_WITH_PREF").substringBefore("composable(Routes.SERVER_GUIDE)")
        assertTrue(detail.contains("getStateFlow(SERVER_OPEN_CLIENT_SETUP, false)"))
        assertTrue(detail.contains("openClientSetupRequest = openClientSetup"))
        assertTrue(detail.contains("onClientSetupOpened = { entry.savedStateHandle[SERVER_OPEN_CLIENT_SETUP] = false }"))
    }
}
