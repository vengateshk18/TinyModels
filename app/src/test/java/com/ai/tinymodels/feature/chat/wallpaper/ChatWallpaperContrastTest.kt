package com.ai.tinymodels.feature.chat.wallpaper

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.ai.tinymodels.core.ui.theme.colorSchemeFor
import com.ai.tinymodels.domain.model.AppTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class ChatWallpaperContrastTest {
    @Test fun messageFooterAndStarterTitleStayReadableAcrossBundledPalettes() {
        for (theme in AppTheme.entries) {
            for (dark in listOf(false, true)) {
                val colors = colorSchemeFor(theme, dark)
                val base = colors.background
                val fullyOpaqueMaskPixel = colors.onSurface
                    .copy(alpha = wallpaperOpacity(base.luminance(), hasTile = true))
                    .compositeOver(base)
                for (ink in listOf(colors.onSurfaceVariant, colors.onSurface)) {
                    for (backdrop in listOf(base, fullyOpaqueMaskPixel)) {
                        val ratio = contrast(ink, backdrop)
                        assertTrue("$theme dark=$dark foreground=$ink background=$backdrop: $ratio", ratio >= 4.5f)
                    }
                }
            }
        }
    }

    @Test fun specialBackgroundWashKeepsTextReadable() {
        for (theme in AppTheme.entries) for (dark in listOf(false, true)) {
            val colors = colorSchemeFor(theme, dark)
            for (wash in listOf(colors.primary, colors.tertiary)) {
                val washed = wash.copy(alpha = SPECIAL_WASH_ALPHA).compositeOver(colors.background)
                val inked = colors.onSurface.copy(alpha = wallpaperOpacity(colors.background.luminance(), hasTile = true))
                    .compositeOver(washed)
                for (ink in listOf(colors.onSurfaceVariant, colors.onSurface)) {
                    val ratio = contrast(ink, inked)
                    assertTrue("$theme dark=$dark wash=$wash: $ratio", ratio >= 4.5f)
                }
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (max(x, y) + 0.05f) / (min(x, y) + 0.05f)
    }
}
