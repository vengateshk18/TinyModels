package com.ai.tinymodels.feature.games

import kotlin.math.min

/** How a game screen arranges its board (or prompt) and its controls. */
internal enum class GamePaneMode {
    /** One centred, scrolling column: portrait phones, narrow or very short windows. */
    STACKED,

    /** Board on the start side sized by height, controls on the end side: landscape phones, tablets, foldables. */
    TWO_PANE
}

/** How wide a board is for a given height, so a landscape pane can size it by the height it has. */
internal sealed interface BoardShape {
    fun widthForHeight(height: Float): Float

    /** A board drawn at a fixed width:height ratio, such as XO (square) or Connect Four. */
    data class Ratio(val aspect: Float) : BoardShape {
        override fun widthForHeight(height: Float): Float = height * aspect
    }

    /** Square tiles in [columns] x [rows] with [gap] dp between them, such as the Words board. */
    data class TileGrid(val columns: Int, val rows: Int, val gap: Float) : BoardShape {
        override fun widthForHeight(height: Float): Float {
            val tile = ((height - (rows - 1) * gap) / rows).coerceAtLeast(0f)
            return tile * columns + (columns - 1) * gap
        }

        fun tileForWidth(width: Float): Float = ((width - (columns - 1) * gap) / columns).coerceAtLeast(0f)
    }

    companion object {
        val Square = Ratio(1f)
    }
}

/** Layout decisions for every game screen, in dp, measured from the space left after system bars and cutouts. */
internal object GameLayoutSpec {
    const val TWO_PANE_MIN_WIDTH = 520f
    const val TWO_PANE_MIN_HEIGHT = 152f
    const val TWO_PANE_MAX_WIDTH = 1200f
    const val TWO_PANE_PADDING_H = 16f
    const val TWO_PANE_PADDING_V = 10f
    const val PANE_GAP = 20f
    const val STACKED_PADDING_H = 20f
    const val STACKED_PADDING_V = 10f
    const val MIN_BOARD_WIDTH = 120f
    private const val SHORT_PANE = 360f
    private const val SHORT_WINDOW = 480f
    private const val LETTER_SIZE = 24f
    private const val LETTER_SHARE = .52f

    /** Two panes once the space is wider than tall and has room for both; otherwise one stacked column. */
    fun mode(width: Float, height: Float): GamePaneMode =
        if (width >= TWO_PANE_MIN_WIDTH && width > height && height >= TWO_PANE_MIN_HEIGHT) GamePaneMode.TWO_PANE
        else GamePaneMode.STACKED

    /** Height a two-pane board may use, after the panes' own vertical padding. */
    fun boardViewport(paneHeight: Float): Float = (paneHeight - 2 * TWO_PANE_PADDING_V).coerceAtLeast(0f)

    /** Board width: sized by [viewportHeight] in two panes (null when stacked), never past [maxWidth]. */
    fun boardWidth(viewportHeight: Float?, shape: BoardShape, maxWidth: Float): Float {
        if (viewportHeight == null) return maxWidth
        return shape.widthForHeight(viewportHeight).coerceIn(min(MIN_BOARD_WIDTH, maxWidth), maxWidth)
    }

    /** Words on-screen key height; shorter keys when a landscape pane cannot fit the full keyboard. */
    fun keyHeight(paneHeight: Float?): Float = if (paneHeight != null && paneHeight < SHORT_PANE) 40f else 48f

    /** Words letter size in dp: the portrait size (scaled by the font setting) but never larger than the tile allows. */
    fun letterSize(tile: Float, fontScale: Float): Float = min(LETTER_SIZE * fontScale, tile * LETTER_SHARE)

    /** Two buttons share a line only while their labels surely fit; large text gets a line for each. */
    fun buttonsShareLine(fontScale: Float): Boolean = fontScale <= 1.15f

    /** Setup's pinned Start bar gives the panes more room in short (landscape phone) windows. */
    fun compactStartBar(height: Float): Boolean = height < SHORT_WINDOW
}
