package com.ai.tinymodels.feature.server

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

internal data class ServerColorPair(val container: Color, val content: Color)

internal data class ServerDetailColors(
    val page: Color, val card: Color, val ink: Color, val soft: Color, val line: Color,
    val accent: Color, val action: ServerColorPair, val selected: ServerColorPair,
    val live: ServerColorPair, val liveIcon: Color, val failure: ServerColorPair, val error: Color,
) {
    fun hero(phase: ServerHeroPhase) = when (phase) {
        ServerHeroPhase.LIVE -> live
        ServerHeroPhase.START_ERROR -> failure
        else -> selected
    }
}

internal fun serverDetailColors(theme: ColorScheme): ServerDetailColors = with(theme) {
    ServerDetailColors(
        page = surface, card = surfaceContainerLow, ink = onSurface,
        soft = onSurfaceVariant, line = outlineVariant,
        accent = readableOn(primary, onPrimaryContainer, listOf(surfaceContainerLow)),
        action = serverAction(),
        selected = ServerColorPair(primaryContainer, onPrimaryContainer),
        live = ServerColorPair(secondaryContainer, onSecondaryContainer),
        liveIcon = readableOn(secondary, onSecondaryContainer, listOf(surfaceContainerLow)),
        failure = ServerColorPair(errorContainer, onErrorContainer),
        error = readableOn(error, onErrorContainer, listOf(surfaceContainerLow)),
    )
}

internal data class GuideColors(
    val background: Color, val top: Color, val card: Color, val subtle: Color, val border: Color,
    val selected: ServerColorPair, val accent: Color, val action: ServerColorPair,
    val text: Color, val muted: Color, val live: ServerColorPair, val literal: Color,
)

internal fun serverGuideColors(theme: ColorScheme): GuideColors = with(theme) {
    GuideColors(
        background = surface, top = surfaceContainer, card = surfaceContainerLow,
        subtle = surfaceContainerHigh, border = outlineVariant,
        selected = ServerColorPair(primaryContainer, onPrimaryContainer),
        accent = readableOn(primary, onPrimaryContainer, listOf(surface, surfaceContainer, surfaceContainerLow, surfaceContainerHigh)),
        action = serverAction(), text = onSurface, muted = onSurfaceVariant,
        live = ServerColorPair(secondaryContainer, onSecondaryContainer),
        literal = readableOn(tertiary, onTertiaryContainer, listOf(surfaceContainerLow, surfaceContainerHigh)),
    )
}

private fun ColorScheme.serverAction(): ServerColorPair =
    if (serverContrast(primary, onPrimary) >= TextContrast) ServerColorPair(primary, onPrimary)
    else ServerColorPair(primaryContainer, onPrimaryContainer)

// Some custom palettes have a primary tone that works for decoration but not small
// labels on a surface. Prefer another tone from the same palette before using neutral ink.
private fun ColorScheme.readableOn(color: Color, alternative: Color, surfaces: List<Color>): Color =
    listOf(color, alternative, onSurface).firstOrNull { candidate ->
        surfaces.all { serverContrast(candidate, it) >= TextContrast }
    } ?: onSurface

internal fun serverContrast(first: Color, second: Color): Float {
    val a = first.luminance()
    val b = second.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

private const val TextContrast = 4.5f
