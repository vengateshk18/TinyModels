package com.ai.tinymodels.feature.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontRouteTest {
    private fun source(path: String) = File("src/main/java/com/ai/tinymodels/feature", path).readText()

    @Test
    fun `Settings opens a dedicated Font destination`() {
        val navigation = source("navigation/TinyModelsApp.kt")
        assertTrue("Settings should link to Font and back should pop the route",
            "onFont = { navController.navigate(Routes.FONT)" in navigation &&
                "composable(Routes.FONT)" in navigation &&
                "FontDetailScreen(onBack = { navController.popBackStack() })" in navigation)
    }

    @Test
    fun `Settings displays the chosen family and size instead of embedding the editors`() {
        val settings = source("settings/SettingsScreen.kt")
        assertTrue("Show the saved family and size on the Font row",
            "R.string.settings_font_summary" in settings &&
                "settings.fontChoice.labelRes" in settings &&
                "settings.fontScale" in settings &&
                "onClick = onFont" in settings)
        assertFalse("The old sheet and inline slider must no longer appear in Settings",
            "FontBottomSheet(" in settings || "FontSizeSetting(" in settings)
    }
    @Test
    fun `the Font ad appears once after the controls and choices`() {
        val content = source("settings/FontDetailScreen.kt")
            .substringAfter("private fun FontContent(")
            .substringBefore("private fun FontSizePanel(")
        val ad = content.indexOf("ad()")
        assertTrue("An ad is mounted", ad >= 0)
        assertTrue("Only one shared slot is mounted", ad == content.lastIndexOf("ad()"))
        assertTrue("The slot follows the family list in every layout", ad > content.lastIndexOf("FontFamilies("))
    }

    @Test
    fun `the Settings summary identifies the platform font explicitly`() {
        val settings = source("settings/SettingsScreen.kt")
        assertTrue("System should be presented as System font in the summary",
            "R.string.settings_font_system_summary_name" in settings)
    }
    @Test
    fun `Font and Themes share a visible header above the page background`() {
        val font = source("settings/FontDetailScreen.kt")
        val themes = source("settings/AppearanceDetailScreen.kt")
        for (screen in listOf(font, themes)) {
            assertTrue("Use a distinct shared settings header",
                "SettingsDetailTopBar(" in screen && "containerColor = colors.surfaceContainerLow" in screen)
        }
        val header = source("settings/SettingsDetailTopBar.kt")
        assertTrue("Use a contrasting surface and a divider",
            "containerColor = colors.surfaceContainerHigh" in header && "HorizontalDivider(" in header)
    }
}
