package com.ai.tinymodels.feature.applock

import androidx.compose.ui.graphics.lerp
import com.ai.tinymodels.core.ui.theme.colorSchemeFor
import com.ai.tinymodels.domain.model.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockPaletteTest {
    @Test
    fun `all palettes and brightness modes supply the lock screen accents independently`() {
        for (theme in AppTheme.entries) {
            val light = AppLockPalette(colorSchemeFor(theme, false))
            val dark = AppLockPalette(colorSchemeFor(theme, true))
            assertNotEquals(theme.name, light.background, dark.background)
            for (palette in listOf(light, dark)) {
                val colors = palette.scheme
                assertEquals(colors.surface, palette.background.first())
                assertEquals(colors.surfaceContainer, palette.background.last())
                assertEquals(colors.tertiary, palette.ribbon.first())
                assertEquals(colors.primary, palette.ribbon[2])
                assertEquals(colors.secondary, palette.ribbon.last())
            }
        }
    }

    @Test
    fun `labels maintain contrast across the key glass and action gradients`() {
        for (theme in AppTheme.entries) {
            for (dark in listOf(false, true)) {
                val palette = AppLockPalette(colorSchemeFor(theme, dark))
                assertEquals(palette.scheme.onPrimary, palette.actionContent)
                assertReadable(theme, dark, palette.action, palette.actionContent)
                assertReadable(theme, dark, palette.glass, palette.scheme.onSurface)
            }
        }
    }

    private fun assertReadable(
        theme: AppTheme, dark: Boolean, stops: List<androidx.compose.ui.graphics.Color>,
        label: androidx.compose.ui.graphics.Color
    ) {
        for ((a, b) in stops.zipWithNext()) {
            for (point in 0..10) {
                val contrast = colorContrast(lerp(a, b, point / 10f), label)
                assertTrue("$theme dark=$dark contrast=$contrast", contrast >= 4.5f)
            }
        }
    }
}
