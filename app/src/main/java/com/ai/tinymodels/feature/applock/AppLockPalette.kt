package com.ai.tinymodels.feature.applock

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** Decorative ramps built from the same Material roles as the rest of TinyModels. */
internal class AppLockPalette(val scheme: ColorScheme) {
    val background = listOf(scheme.surface, scheme.surfaceContainerLow, scheme.surfaceContainer)
    val glass = listOf(scheme.surfaceContainerHigh, scheme.surfaceContainer, scheme.surfaceContainerHighest)
    val rim = listOf(scheme.outlineVariant, scheme.outline.copy(alpha = .42f), scheme.outlineVariant)

    val ribbon = listOf(scheme.tertiary, lerp(scheme.tertiary, scheme.primary, .45f),
        scheme.primary, lerp(scheme.primary, scheme.secondary, .65f), scheme.secondary)

    val actionContent = scheme.onPrimary
    private val actionBase = readableActionBase()
    val action = listOf(actionTint(scheme.secondary), actionBase, actionTint(scheme.tertiary))

    private fun readableActionBase(): Color {
        if (colorContrast(scheme.primary, actionContent) >= 4.55f) return scheme.primary
        // Some built-in accent/label pairs narrowly miss 4.5:1. Correct the
        // tint locally without changing the user's palette in the rest of the app.
        val neutral = listOf(scheme.surface, scheme.onSurface, Color.Black, Color.White)
            .filter { colorContrast(it, actionContent) >= 4.55f }.first()
        return (1..20).map { lerp(scheme.primary, neutral, it / 20f) }
            .firstOrNull { colorContrast(it, actionContent) >= 4.55f } ?: neutral
    }

    private fun actionTint(tint: Color): Color {
        // Retain the gradient if the button label stays readable across it.
        for (step in 5 downTo 1) {
            val color = lerp(actionBase, tint, step * .06f)
            if (colorContrast(color, actionContent) >= 4.55f &&
                colorContrast(lerp(actionBase, color, .5f), actionContent) >= 4.55f
            ) return color
        }
        return actionBase
    }
}

internal fun colorContrast(first: Color, second: Color): Float {
    val a = first.luminance()
    val b = second.luminance()
    return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
}

@Composable
internal fun appLockPalette(): AppLockPalette {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) { AppLockPalette(scheme) }
}
