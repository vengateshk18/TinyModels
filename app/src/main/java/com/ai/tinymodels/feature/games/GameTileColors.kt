package com.ai.tinymodels.feature.games

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

internal data class GameTileColors(
    val surface: Color,
    val title: Color,
    val description: Color,
    val icon: Color,
    val action: Color,
    val border: Color? = null
)

internal fun ColorScheme.gameTileColors(tile: GameTile): GameTileColors {
    // The selected TinyModels theme may override the system's brightness.
    if (surface.luminance() < onSurface.luminance()) {
        return GameTileColors(
            surface = inverseSurface,
            title = inverseOnSurface,
            description = inverseOnSurface.copy(alpha = .8f),
            icon = inversePrimary.copy(alpha = .9f),
            action = inversePrimary
        )
    }

    val (tint, accent) = when (tile) {
        GameTile.CHESS, GameTile.XO, GameTile.RIDDLES -> primaryContainer to onPrimaryContainer
        GameTile.CONNECT_FOUR, GameTile.TWENTY_QUESTIONS -> secondaryContainer to onSecondaryContainer
        GameTile.WORDS, GameTile.PAPER_QUIZ -> tertiaryContainer to onTertiaryContainer
    }
    return GameTileColors(
        surface = lerp(surfaceContainerLowest, tint, .48f),
        title = onSurface,
        description = onSurfaceVariant,
        icon = accent,
        action = accent,
        border = accent.copy(alpha = .18f)
    )
}
