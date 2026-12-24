package com.ai.tinymodels.domain.games.chess

import com.ai.tinymodels.domain.games.MoveNote
import com.ai.tinymodels.domain.games.RatedMove
import kotlin.math.abs

/**
 * A small calculator: it looks [depth] moves ahead, follows captures to their end and counts material and
 * good squares. It keeps the last depth that finished within [budget] positions, so a phone never waits long.
 */
class ChessEngine(private val depth: Int, private val budget: Int = 120_000, private val keepGoing: () -> Boolean = { true }) {
    private var visited = 0
    private val moves = Array(MAX_PLY) { IntArray(ChessPosition.MAX_MOVES) }

    private class BudgetSpent : RuntimeException(null, null, false, false)

    /** Every legal move for the side to move, best first; [RatedMove.move] is a packed [ChessMove]. */
    fun rate(position: ChessPosition): List<RatedMove> {
        var root = position.legalMoves().map { RatedMove(it.pack(), 0, MoveNote.EVEN) }
        if (root.isEmpty()) return root
        visited = 0
        for (target in 1..depth) {
            val next = try {
                rateAt(position, root, target)
            } catch (_: BudgetSpent) {
                break
            }
            root = next
            if (abs(root.first().score) > MATE - MAX_PLY && target > 1) break
        }
        val best = root.first().score
        return root.map { it.copy(note = note(position, it, best)) }
    }

    private fun rateAt(position: ChessPosition, root: List<RatedMove>, target: Int): List<RatedMove> {
        var best = -INFINITY
        return root.map { rated ->
            // Anything this far behind the best move is a blunder; how bad exactly does not matter.
            val floor = maxOf(-INFINITY, best - BLUNDER - 1)
            val score = -search(position.play(rated.move), target - 1, -INFINITY, -floor, 1)
            best = maxOf(best, score)
            rated.copy(score = score)
        }.sortedByDescending { it.score }
    }

    private fun note(position: ChessPosition, rated: RatedMove, best: Int): MoveNote = when {
        rated.score == MATE - 1 -> MoveNote.WINS_NOW
        rated.score > MATE - MAX_PLY -> MoveNote.WINNING
        rated.score <= best - BLUNDER || rated.score < -MATE + MAX_PLY -> MoveNote.LOSING
        rated.score <= best - RISKY -> MoveNote.RISKY
        rated.score >= STRONG && (rated.score == best || position.inCheck) -> MoveNote.STRONG
        else -> MoveNote.EVEN
    }

    private fun search(position: ChessPosition, left: Int, from: Int, to: Int, ply: Int): Int {
        if (++visited > budget || visited and 1023 == 0 && !keepGoing()) throw BudgetSpent()
        if (position.halfmoveClock >= 100) return 0
        val check = position.attacked(position.kingSquare(position.whiteToMove), !position.whiteToMove)
        // A check is never the end of a line.
        if (left <= 0 && !check || ply >= MAX_PLY - 1) return quiet(position, from, to, ply)
        var alpha = from
        var any = false
        val list = moves[ply]
        val count = position.candidates(list, capturesOnly = false)
        order(position, list, count)
        for (index in 0 until count) {
            val next = position.play(list[index])
            if (next.attacked(next.kingSquare(position.whiteToMove), !position.whiteToMove)) continue
            any = true
            val score = -search(next, left - 1, -to, -alpha, ply + 1)
            if (score >= to) return score
            if (score > alpha) alpha = score
        }
        return if (any) alpha else if (check) ply - MATE else 0
    }

    /** Only captures, until nothing hangs any more. */
    private fun quiet(position: ChessPosition, from: Int, to: Int, ply: Int): Int {
        if (++visited > budget) throw BudgetSpent()
        val now = evaluate(position)
        if (now >= to || ply >= MAX_PLY - 1) return now
        var alpha = maxOf(from, now)
        val list = moves[ply]
        val count = position.candidates(list, capturesOnly = true)
        order(position, list, count)
        for (index in 0 until count) {
            val next = position.play(list[index])
            if (next.attacked(next.kingSquare(position.whiteToMove), !position.whiteToMove)) continue
            val score = -quiet(next, -to, -alpha, ply + 1)
            if (score >= to) return score
            if (score > alpha) alpha = score
        }
        return alpha
    }

    /** Big victims of small attackers first: good moves early cut off most of the rest. */
    private fun order(position: ChessPosition, list: IntArray, count: Int) {
        fun worth(bits: Int): Int {
            val victim = VALUES[abs(position.board[(bits shr 6) and 63].toInt())]
            val attacker = abs(position.board[bits and 63].toInt())
            return (if (victim > 0) victim * 8 - attacker else 0) + VALUES[bits shr 12]
        }
        for (index in 1 until count) {
            val move = list[index]
            val value = worth(move)
            if (value == 0) continue
            var at = index - 1
            while (at >= 0 && worth(list[at]) < value) { list[at + 1] = list[at]; at-- }
            list[at + 1] = move
        }
    }

    private fun evaluate(position: ChessPosition): Int {
        var score = 0
        var heavy = 0
        for (square in 0 until 64) {
            val piece = position.board[square].toInt()
            if (piece == 0) continue
            val kind = abs(piece)
            if (kind in 2..5) heavy += VALUES[kind]
            val seen = if (piece > 0) square else square xor 56
            val value = VALUES[kind] + if (kind == 6) 0 else place(kind, seen)
            score += if (piece > 0) value else -value
        }
        val ending = heavy < 2_600
        score += king(position.whiteKing, ending) - king(position.blackKing xor 56, ending)
        return (if (position.whiteToMove) score else -score) + 8
    }

    /** Small rewards for good squares, seen from White's side. */
    private fun place(kind: Int, square: Int): Int {
        val file = square and 7
        val rank = square shr 3
        val center = 3 - maxOf(abs(2 * file - 7), abs(2 * rank - 7)) / 2
        return when (kind) {
            1 -> rank * rank * 2 + (if (file in 3..4 && rank in 3..4) 18 else 0) - (if (file in 3..4 && rank == 1) 14 else 0)
            2 -> center * 12 - 14
            3 -> center * 7 - (if (rank == 0) 10 else 0)
            4 -> if (rank == 6) 18 else if (file in 3..4 && rank == 0) 8 else 0
            else -> center * 3
        }
    }

    private fun king(square: Int, ending: Boolean): Int {
        val file = square and 7
        val rank = square shr 3
        return if (ending) (3 - maxOf(abs(2 * file - 7), abs(2 * rank - 7)) / 2) * 14
        else -rank * 22 + (if (rank == 0 && (file <= 2 || file == 6)) 30 else 0)
    }

    companion object {
        internal const val MATE = 30_000
        private const val INFINITY = 32_000
        private const val MAX_PLY = 40
        private const val BLUNDER = 250
        private const val RISKY = 90
        private const val STRONG = 120
        private val VALUES = intArrayOf(0, 100, 320, 330, 500, 900, 0)

        /** Fast enough to run after every move of the model. */
        fun forLevel(level: com.ai.tinymodels.domain.games.GameLevel) = when (level) {
            com.ai.tinymodels.domain.games.GameLevel.MASTER -> ChessEngine(depth = 5, budget = 260_000)
            com.ai.tinymodels.domain.games.GameLevel.HARD -> ChessEngine(depth = 3)
            else -> ChessEngine(depth = 2, budget = 40_000)
        }
    }
}
