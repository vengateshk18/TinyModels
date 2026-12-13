package com.ai.tinymodels.domain.games

enum class XoMark {
    X, O;

    val other: XoMark get() = if (this == X) O else X
}

enum class XoResult { IN_PROGRESS, HUMAN_WIN, MODEL_WIN, DRAW }

/** Move order is the source of truth for each position, including whose turn it is. */
class XoBoard private constructor(val humanMark: XoMark, val moves: String) {
    val cells: List<XoMark?> = List(9) { cell ->
        when (val move = moves.indexOf('0' + cell)) {
            -1 -> null
            else -> if (move % 2 == 0) humanMark else humanMark.other
        }
    }
    val winningLine: List<Int> = lines.firstOrNull { (first, second, third) ->
        cells[first] != null && cells[first] == cells[second] && cells[first] == cells[third]
    }.orEmpty()
    val result: XoResult = when {
        winningLine.isNotEmpty() -> if (cells[winningLine.first()] == humanMark) XoResult.HUMAN_WIN else XoResult.MODEL_WIN
        moves.length == 9 -> XoResult.DRAW
        else -> XoResult.IN_PROGRESS
    }
    val humanTurn: Boolean = moves.length % 2 == 0
    val availableMoves: List<Int> =
        if (result == XoResult.IN_PROGRESS) cells.indices.filter { cells[it] == null } else emptyList()

    fun play(cell: Int, human: Boolean): XoBoard? =
        if (humanTurn == human && cell in availableMoves) XoBoard(humanMark, moves + ('0' + cell)) else null

    internal fun rankedModelMoves(): List<Int> = availableMoves.sortedBy { cell ->
        when {
            wouldCompleteLine(cell, humanMark.other) -> 0
            wouldCompleteLine(cell, humanMark) -> 1
            cell == 4 -> 2
            cell % 2 == 0 -> 3
            else -> 4
        }
    }

    private fun wouldCompleteLine(cell: Int, mark: XoMark): Boolean = lines.any { line ->
        cell in line && line.all { it == cell || cells[it] == mark }
    }

    companion object {
        private val lines = listOf(
            listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
            listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
            listOf(0, 4, 8), listOf(2, 4, 6)
        )

        fun start(humanMark: XoMark) = XoBoard(humanMark, "")

        fun restore(humanMark: XoMark, moves: String): XoBoard {
            var board = start(humanMark)
            for (cell in moves) {
                board = requireNotNull(board.play(cell - '0', board.humanTurn)) { "Invalid XO move history" }
            }
            return board
        }
    }
}
