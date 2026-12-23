package com.ai.tinymodels.domain.games

import kotlin.math.abs

/**
 * An alpha-beta Connect Four searcher on bitboards with a transposition table.
 * It deepens one ply at a time and keeps the last depth that finished within [nodeBudget],
 * so a phone never waits more than a fraction of a second.
 */
class ConnectFourEngine private constructor(val depth: Int, private val nodeBudget: Long) {

    /** Every legal move for the side to move, best first; empty when the game is over. */
    fun rate(board: ConnectFourBoard): List<RatedMove> {
        if (board.result != C4Result.IN_PROGRESS) return emptyList()
        var mine = 0L
        var mask = 0L
        for (column in 0 until COLUMNS) for (row in 0 until ROWS) {
            val owner = board.owner(column, row) ?: continue
            mask = mask or bit(column, row)
            if (owner == board.humanTurn) mine = mine or bit(column, row)
        }
        val moves = board.moves.length
        val search = Search(nodeBudget)
        var scores: IntArray? = null
        for (target in 1..depth) {
            scores = try {
                rootScores(search, mine, mask, moves, target)
            } catch (_: BudgetSpent) {
                break
            }
            if (scores.max() >= DECIDED || scores.all { it <= -DECIDED || it == ILLEGAL }) break
        }
        val final = scores ?: rootScores(Search(Long.MAX_VALUE), mine, mask, moves, 1)
        val playable = (0 until COLUMNS).filter { final[it] != ILLEGAL }
        val best = playable.maxOf { final[it] }
        val theirs = mine xor mask
        return playable.map { column ->
            val score = final[column]
            val note = when {
                wins(mine, mask, column) -> MoveNote.WINS_NOW
                score <= -DECIDED -> MoveNote.LOSING
                wins(theirs, mask, column) -> MoveNote.BLOCKS_WIN
                score >= DECIDED -> MoveNote.WINNING
                score < best - RISKY_GAP -> MoveNote.RISKY
                score >= STRONG_SCORE && score >= best - RISKY_GAP / 2 -> MoveNote.STRONG
                else -> MoveNote.EVEN
            }
            RatedMove(column, score, note)
        }.sortedWith(
            compareByDescending<RatedMove> { it.score }
                .thenBy { it.note.ordinal }
                .thenBy { abs(it.move - COLUMNS / 2) }
        )
    }

    private fun rootScores(search: Search, mine: Long, mask: Long, moves: Int, depth: Int): IntArray =
        IntArray(COLUMNS) { column ->
            when {
                !canPlay(mask, column) -> ILLEGAL
                wins(mine, mask, column) -> WIN - 1
                else -> -search.negamax(mine xor mask, play(mask, column), moves + 1, depth - 1, -INFINITY, INFINITY, 1)
            }
        }

    private class BudgetSpent : RuntimeException() {
        override fun fillInStackTrace(): Throwable = this
    }

    private class Search(private val budget: Long) {
        private var nodes = 0L
        private val keys = LongArray(TABLE)
        private val values = IntArray(TABLE)
        private val depths = ByteArray(TABLE)
        private val bounds = ByteArray(TABLE)

        /** Value for the side to move, whose discs are [mine], [ply] half-moves below the root. */
        fun negamax(mine: Long, mask: Long, moves: Int, depth: Int, alphaIn: Int, betaIn: Int, ply: Int): Int {
            if (++nodes > budget) throw BudgetSpent()
            if (moves == COLUMNS * ROWS) return 0
            for (column in 0 until COLUMNS) {
                if (canPlay(mask, column) && wins(mine, mask, column)) return WIN - (ply + 1)
            }
            val theirs = mine xor mask
            var forced = -1
            for (column in 0 until COLUMNS) {
                if (canPlay(mask, column) && wins(theirs, mask, column)) {
                    if (forced >= 0) return -(WIN - (ply + 2))
                    forced = column
                }
            }
            if (moves + 1 == COLUMNS * ROWS) return 0
            if (depth <= 0) return evaluate(mine, theirs)

            var alpha = alphaIn
            var beta = betaIn
            val key = mine + mask
            val slot = ((key * HASH) ushr (64 - TABLE_BITS)).toInt()
            if (keys[slot] == key && depths[slot] >= depth) {
                val stored = values[slot]
                when (bounds[slot].toInt()) {
                    EXACT -> return stored
                    LOWER -> alpha = maxOf(alpha, stored)
                    UPPER -> beta = minOf(beta, stored)
                }
                if (alpha >= beta) return stored
            }
            var best = -INFINITY
            for (column in ORDER) {
                if (!canPlay(mask, column) || (forced >= 0 && column != forced)) continue
                val score = -negamax(theirs, play(mask, column), moves + 1, depth - 1, -beta, -alpha, ply + 1)
                if (score > best) best = score
                if (score > alpha) alpha = score
                if (alpha >= beta) break
            }
            keys[slot] = key
            values[slot] = best
            depths[slot] = depth.toByte()
            bounds[slot] = when {
                best <= alphaIn -> UPPER
                best >= beta -> LOWER
                else -> EXACT
            }.toByte()
            return best
        }
    }

    companion object {
        private const val COLUMNS = ConnectFourBoard.COLUMNS
        private const val ROWS = ConnectFourBoard.ROWS
        private const val STRIDE = ROWS + 1
        private const val WIN = 100_000
        private const val DECIDED = WIN - 100
        private const val INFINITY = 1_000_000
        private const val ILLEGAL = Int.MIN_VALUE
        private const val RISKY_GAP = 24
        private const val STRONG_SCORE = 20
        private const val TABLE_BITS = 17
        private const val TABLE = 1 shl TABLE_BITS
        private const val HASH = -0x61c8864680b583ebL
        private const val EXACT = 1
        private const val LOWER = 2
        private const val UPPER = 3
        private val ORDER = intArrayOf(3, 2, 4, 1, 5, 0, 6)
        private val WEIGHTS = intArrayOf(0, 1, 4, 16, 0)
        private val CENTER = (0 until ROWS).fold(0L) { acc, row -> acc or bit(COLUMNS / 2, row) }
        private val WINDOWS: LongArray = buildList {
            for (column in 0 until COLUMNS) for (row in 0 until ROWS) {
                for ((dc, dr) in listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)) {
                    val end = column + 3 * dc to row + 3 * dr
                    if (end.first !in 0 until COLUMNS || end.second !in 0 until ROWS) continue
                    add((0 until 4).fold(0L) { acc, step -> acc or bit(column + step * dc, row + step * dr) })
                }
            }
        }.toLongArray()

        fun forLevel(level: GameLevel): ConnectFourEngine = when (level) {
            GameLevel.EASY -> ConnectFourEngine(depth = 2, nodeBudget = 20_000)
            GameLevel.MEDIUM -> ConnectFourEngine(depth = 4, nodeBudget = 100_000)
            GameLevel.HARD -> ConnectFourEngine(depth = 8, nodeBudget = 500_000)
            GameLevel.MASTER -> ConnectFourEngine(depth = 14, nodeBudget = 1_200_000)
        }

        private fun bit(column: Int, row: Int): Long = 1L shl (column * STRIDE + row)
        private fun bottom(column: Int): Long = 1L shl (column * STRIDE)
        private fun columnMask(column: Int): Long = ((1L shl ROWS) - 1) shl (column * STRIDE)
        private fun canPlay(mask: Long, column: Int): Boolean = mask and (1L shl (column * STRIDE + ROWS - 1)) == 0L
        private fun play(mask: Long, column: Int): Long = mask or (mask + bottom(column))

        /** True when the side owning [discs] completes four by playing [column]. */
        private fun wins(discs: Long, mask: Long, column: Int): Boolean =
            aligned(discs or ((mask + bottom(column)) and columnMask(column)))

        private fun aligned(position: Long): Boolean {
            for (shift in intArrayOf(1, STRIDE, STRIDE - 1, STRIDE + 1)) {
                val pairs = position and (position ushr shift)
                if (pairs and (pairs ushr (2 * shift)) != 0L) return true
            }
            return false
        }

        private fun evaluate(mine: Long, theirs: Long): Int {
            var score = 3 * (java.lang.Long.bitCount(mine and CENTER) - java.lang.Long.bitCount(theirs and CENTER))
            for (window in WINDOWS) {
                val own = java.lang.Long.bitCount(window and mine)
                val other = java.lang.Long.bitCount(window and theirs)
                if (other == 0) score += WEIGHTS[own] else if (own == 0) score -= WEIGHTS[other]
            }
            return score
        }
    }
}
