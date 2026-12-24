package com.ai.tinymodels.domain.games

/** A perfect tic-tac-toe solver. Scores favour quicker wins and slower losses. */
object XoEngine {
    private const val WIN = 100
    private val lines = listOf(
        intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
        intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
        intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
    )

    /** Every legal move for the side to move, best first; empty when the game is over. */
    fun rate(board: XoBoard): List<RatedMove> {
        if (board.result != XoResult.IN_PROGRESS) return emptyList()
        val mover = if (board.humanTurn) board.humanMark else board.humanMark.other
        val cells = board.cells.toTypedArray()
        return board.availableMoves.map { cell ->
            cells[cell] = mover
            val score = -search(cells, mover.other, ply = 1)
            cells[cell] = null
            RatedMove(cell, score, note(cells, cell, score, mover))
        }.sortedWith(
            compareByDescending<RatedMove> { it.score }
                .thenBy { it.note.ordinal }
                .thenBy { preference(it.move) }
        )
    }

    /** Negamax value for [toMove] after [ply] half-moves from the root. */
    private fun search(cells: Array<XoMark?>, toMove: XoMark, ply: Int): Int {
        if (wins(cells, toMove.other)) return -(WIN - ply)
        if (cells.none { it == null }) return 0
        var best = Int.MIN_VALUE
        for (cell in cells.indices) {
            if (cells[cell] != null) continue
            cells[cell] = toMove
            best = maxOf(best, -search(cells, toMove.other, ply + 1))
            cells[cell] = null
        }
        return best
    }

    private fun note(cells: Array<XoMark?>, cell: Int, score: Int, model: XoMark): MoveNote {
        cells[cell] = model
        val wins = wins(cells, model)
        cells[cell] = model.other
        val blocks = wins(cells, model.other)
        cells[cell] = null
        return when {
            wins -> MoveNote.WINS_NOW
            score < 0 -> MoveNote.LOSING
            blocks -> MoveNote.BLOCKS_WIN
            score > 0 -> MoveNote.WINNING
            else -> MoveNote.EVEN
        }
    }

    private fun wins(cells: Array<XoMark?>, mark: XoMark): Boolean =
        lines.any { line -> line.all { cells[it] == mark } }

    /** Centre, then corners, then edges, so equal moves read naturally. */
    private fun preference(cell: Int): Int = when {
        cell == 4 -> 0
        cell % 2 == 0 -> 1
        else -> 2
    }
}
