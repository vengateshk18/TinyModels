package com.ai.tinymodels.feature.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearancePaletteControlsTest {
    private val source = File(
        "src/main/java/com/ai/tinymodels/feature/settings/AppearanceColors.kt"
    ).readText()

    @Test
    fun `wallpaper notice lives inside a clickable palette row`() {
        val row = source.substringAfter("HorizontalDivider(").substringBefore("fun AppearancePaletteSheet(")
        val action = row.indexOf("onClick = onOpenPalettes")
        val notice = row.indexOf("R.string.settings_appearance_palette_overridden")
        assertTrue("Wallpaper colors must not replace the palette action", action >= 0 && notice > action)
    }

    @Test
    fun `selected row does not paint the middle swatch as its own background`() {
        val rows = source.substringAfter("fun AppearancePaletteList(").substringBefore("fun PaletteSwatch(")
        assertFalse("Selection must not swallow the secondary swatch", "colors.secondaryContainer" in rows)
        assertTrue("Palette choices remain accessible as a radio group", "Role.RadioButton" in rows)
    }
}
