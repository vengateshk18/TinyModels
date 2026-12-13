package com.ai.tinymodels.feature.games

import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoMark

/** One miniature round for Home. Compose scales this timeline to the system motion setting. */
internal object FirstGameMotion {
    val board = XoBoard.restore(XoMark.X, "02468")
    private val reply = board.moves[board.moves.lastIndex - 1].digitToInt()
    private val winner = board.moves.last().digitToInt()
    const val durationMs = 1_800

    // Start mid-game, so even the very first frame is a recognizable board.
    fun ink(cell: Int, timeMs: Float): Float = when (cell) {
        reply -> ease(timeMs, start = 100f, span = 340f)
        winner -> ease(timeMs, start = 590f, span = 430f)
        else -> 1f
    }

    fun highlight(cell: Int, timeMs: Float): Float {
        val position = board.winningLine.indexOf(cell)
        return if (position < 0) 0f else ease(timeMs, start = 1_150f + position * 160f, span = 330f)
    }

    private fun ease(timeMs: Float, start: Float, span: Float): Float {
        val t = ((timeMs - start) / span).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
