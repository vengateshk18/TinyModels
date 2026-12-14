package com.ai.tinymodels.feature.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceRouteTest {
    @Test
    fun `Settings opens a dedicated appearance destination`() {
        val navigation = File("src/main/java/com/ai/tinymodels/feature/navigation/TinyModelsApp.kt").readText()
        assertTrue("Settings needs an Appearance detail destination",
            "onAppearance = { navController.navigate(Routes.APPEARANCE)" in navigation &&
                "composable(Routes.APPEARANCE)" in navigation)
    }
    @Test
    fun `Appearance section groups the theme and font destinations with language`() {
        val settings = settingsSource("SettingsScreen.kt")
        val group = settings.substringAfter("private fun AppearancePreferences(")
            .substringBefore("private fun ChatInferenceSection(")
        assertTrue("Appearance is the section heading", "R.string.settings_section_appearance" in group)
        assertTrue("The destination row is in the same group", "R.string.settings_appearance_themes_title" in group &&
            "onClick = onAppearance" in group)
        assertTrue("Language and the Font summary stay in Settings", "R.string.settings_language" in group &&
            "R.string.settings_font_summary" in group && "onClick = onFont" in group)
        assertFalse("Palette controls are no longer duplicated in Settings",
            "viewModel.setDynamicColor(" in settings || "viewModel.setAppTheme(" in settings)
    }

    @Test
    fun `themes screen owns mode palette and wallpaper preferences`() {
        val detail = settingsSource("AppearanceDetailScreen.kt")
        assertTrue("Themes and app icon is the destination title",
            "R.string.settings_appearance_themes_title" in detail)
        assertTrue("All three controls use the existing settings flow", "viewModel.setThemeMode(" in detail &&
            "viewModel.setAppTheme(" in detail && "viewModel.setDynamicColor(" in detail)
        assertFalse("Text and language do not move with color", "AppearancePreferences(" in detail)
    }

    @Test
    fun `wallpaper colors only override palettes on a supported Android version`() {
        val colors = settingsSource("AppearanceDetailScreen.kt")
        assertTrue("Manual palettes stay available when wallpaper colors are unsupported",
            "val wallpaperActive = wallpaperSupported && settings.useDynamicColor" in colors)
        assertTrue("Wallpaper support is checked before rendering the switch",
            "Build.VERSION.SDK_INT >= Build.VERSION_CODES.S" in colors)
    }

    @Test
    fun `palette picker may open while wallpaper colors are active`() {
        val detail = settingsSource("AppearanceDetailScreen.kt")
        assertTrue("Opening the picker does not require changing the switch first",
            "if (showPaletteSheet) {" in detail)
    }

    @Test
    fun `theme selector and compact icon choices are stacked before the ad`() {
        val detail = File("src/main/java/com/ai/tinymodels/feature/settings/AppearanceDetailScreen.kt").readText()
        val theme = detail.indexOf("ThemePreviewPicker(")
        val icons = detail.indexOf("LauncherIconPicker(")
        val ad = detail.indexOf("ad()", icons)
        assertTrue("The production screen mounts the shared native ad",
            "ad = { AppearanceNativeAd() }" in detail)
        assertTrue(theme >= 0 && theme < icons && icons < ad)
        assertTrue("All icon choices share a row at regular text sizes",
            "LauncherIcon.entries.chunked(columns)" in detail && "else -> LauncherIcon.entries.size" in detail)
        assertTrue("Christmas is a selectable icon with a localized label",
            "LauncherIcon.CHRISTMAS -> R.string.settings_icon_christmas" in detail)
    }

    private fun settingsSource(name: String): String =
        File("src/main/java/com/ai/tinymodels/feature/settings", name).readText()
}
