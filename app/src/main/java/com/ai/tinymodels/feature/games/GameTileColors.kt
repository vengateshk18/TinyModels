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
    val (tint, accent) = when (tile) {
        GameTile.CHESS, GameTile.XO, GameTile.RIDDLES -> primaryContainer to onPrimaryContainer
        GameTile.CONNECT_FOUR, GameTile.TWENTY_QUESTIONS -> secondaryContainer to onSecondaryContainer
        GameTile.WORDS, GameTile.PAPER_QUIZ -> tertiaryContainer to onTertiaryContainer
    }
    val dark = surface.luminance() < onSurface.luminance()
    return GameTileColors(
        surface = if (dark) lerp(surfaceContainer, tint, .28f) else lerp(surfaceContainerLowest, tint, .48f),
        title = onSurface,
        description = onSurfaceVariant,
        icon = accent,
        action = onSurface,
        border = accent.copy(alpha = .18f)
    )
}
