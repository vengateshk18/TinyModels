package com.ai.tinymodels.feature.games

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.ai.tinymodels.core.ui.theme.colorSchemeFor
import com.ai.tinymodels.domain.model.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTileColorsTest {
    @Test fun `light game tiles stay bright with readable titles descriptions and actions in every palette`() {
        for (theme in AppTheme.entries) {
            val scheme = colorSchemeFor(theme, darkTheme = false)
            for (tile in GameTile.entries) {
                val colors = scheme.gameTileColors(tile)
                val label = "$theme $tile"
                assertTrue("$label inverted surface", colors.surface.luminance() > .65f)
                for (ink in listOf(colors.title, colors.description, colors.action)) {
                    assertTrue("$label $ink text contrast", contrast(colors.surface, ink) >= 4.5f)
                }
                assertTrue("$label icon contrast", contrast(colors.surface, colors.icon) >= 3f)
            }
        }
    }

    @Test fun `dark game tiles stay dark and readable in every palette`() {
        for (theme in AppTheme.entries) {
            val scheme = colorSchemeFor(theme, darkTheme = true)
            for (tile in GameTile.entries) {
                val colors = scheme.gameTileColors(tile)
                val label = "$theme $tile"
                assertTrue("$label must stay dark", colors.surface.luminance() < .28f)
                for (ink in listOf(colors.title, colors.description, colors.action))
                    assertTrue("$label text contrast", contrast(colors.surface, ink) >= 4.5f)
                assertTrue("$label icon contrast", contrast(colors.surface, colors.icon) >= 3f)
            }
        }
    }

    private fun contrast(surface: Color, ink: Color): Float {
        val a = surface.luminance()
        val b = ink.luminance()
        return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
    }
}
