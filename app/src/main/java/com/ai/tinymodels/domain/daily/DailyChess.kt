package com.ai.tinymodels.domain.daily

import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.ChessMove
import com.ai.tinymodels.domain.games.chess.ChessPosition
import com.ai.tinymodels.domain.games.chess.outcome
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** A chess position where the side to move, the player, can force checkmate in [mateIn] moves. */
data class ChessPuzzle(val fen: String, val mateIn: Int) {
    fun game(): ChessGame = ChessPosition.fromFen(fen).let { ChessGame.from(it, humanWhite = it.whiteToMove) }
}

/** The shipped puzzles; everyone gets the same one on the same date. Made by MakeChessPuzzles in the unit tests. */
class ChessPuzzles private constructor(val all: List<ChessPuzzle>) {
    private val easy = all.filter { it.mateIn <= 2 }
    private val hard = all.filter { it.mateIn > 2 }

    /** Mate in two from Monday to Thursday, mate in three from Friday to Sunday. */
    fun on(date: LocalDate): ChessPuzzle = WeekPlan.pick(date, easy, hard)

    companion object {
        /** Each line is a FEN and the number of moves, with a space between. */
        fun parse(text: String) = ChessPuzzles(text.lineSequence().filter(String::isNotBlank).map { line ->
            ChessPuzzle(line.substringBeforeLast(' '), line.substringAfterLast(' ').trim().toInt())
        }.toList())
    }
}

/** Exact answers about short forced mates. Only used for a few moves ahead, so a phone answers at once. */
object ForcedMate {
    /** The fewest own moves in which the side to move can force checkmate; null when it takes more than [limit]. */
    fun movesToMate(position: ChessPosition, limit: Int): Int? = MateSearch().movesToMate(position, limit)

    /** True when [move] still forces checkmate within [moves] own moves, counting this one. */
    fun keepsMate(position: ChessPosition, move: ChessMove, moves: Int): Boolean = MateSearch().mates(position.play(move), moves)

    /** The reply that holds out longest. */
    fun defend(position: ChessPosition, limit: Int): ChessMove {
        val search = MateSearch()
        return position.legalMoves().maxBy { search.movesToMate(position.play(it), limit) ?: Int.MAX_VALUE }
    }
}

/** [budget] is only for making puzzles: looking stops with [MateSearch.Spent] after that many positions. */
internal class MateSearch(private val budget: Int = Int.MAX_VALUE) {
    class Spent : RuntimeException(null, null, false, false)

    var visited = 0
        private set

    fun movesToMate(position: ChessPosition, limit: Int): Int? = (1..limit).firstOrNull { canMate(position, it) }

    private fun canMate(position: ChessPosition, moves: Int): Boolean {
        val next = after(position)
        // Checks leave the fewest answers, so a mate is nearly always found among them first.
        val (checks, quiet) = next.partition(::inCheck)
        return checks.any { mates(it, moves) } || moves > 1 && quiet.any { mates(it, moves) }
    }

    /** True when the side to move here is mated, or will be within [moves] - 1 further moves whatever it does. */
    fun mates(position: ChessPosition, moves: Int): Boolean {
        val check = inCheck(position)
        if (moves <= 1 && !check) return false
        val replies = after(position)
        if (replies.isEmpty()) return check
        return moves > 1 && replies.all { canMate(it, moves - 1) }
    }

    private fun inCheck(position: ChessPosition) = position.attacked(position.kingSquare(position.whiteToMove), !position.whiteToMove)

    private fun after(position: ChessPosition): List<ChessPosition> {
        val moves = IntArray(ChessPosition.MAX_MOVES)
        val count = position.candidates(moves, capturesOnly = false)
        val next = ArrayList<ChessPosition>(count)
        for (index in 0 until count) {
            if (++visited > budget) throw Spent()
            val played = position.play(moves[index])
            if (!played.attacked(played.kingSquare(position.whiteToMove), !position.whiteToMove)) next += played
        }
        return next
    }
}

sealed interface ChessPuzzleMove {
    /** [shown] is the board with the player's move, [round] continues after the defence has replied. */
    data class Correct(val shown: ChessGame, val round: ChessPuzzleRound) : ChessPuzzleMove
    /** The mate slipped away: [shown] is what the move looked like before it is taken back. */
    data class Wrong(val shown: ChessGame) : ChessPuzzleMove
}

data class ChessPuzzleRound(val puzzle: ChessPuzzle, val game: ChessGame, val movesLeft: Int) {
    val solved: Boolean get() = game.outcome == GameOutcome.WIN

    /** Null when [move] is not legal here. */
    fun play(move: ChessMove): ChessPuzzleMove? {
        if (solved) return null
        val shown = game.play(move) ?: return null
        if (!ForcedMate.keepsMate(game.position, move, movesLeft)) return ChessPuzzleMove.Wrong(shown)
        if (shown.outcome == GameOutcome.WIN) return ChessPuzzleMove.Correct(shown, copy(game = shown, movesLeft = 0))
        val answered = checkNotNull(shown.play(ForcedMate.defend(shown.position, movesLeft - 1)))
        return ChessPuzzleMove.Correct(shown, copy(game = answered, movesLeft = movesLeft - 1))
    }

    /** A move that keeps the mate. */
    fun hint(): ChessMove? = if (solved) null
        else game.position.legalMoves().firstOrNull { ForcedMate.keepsMate(game.position, it, movesLeft) }

    companion object {
        fun start(puzzle: ChessPuzzle) = ChessPuzzleRound(puzzle, puzzle.game(), puzzle.mateIn)
    }
}

/** Today's chess puzzle and what this player has done with it. */
interface DailyChessSource {
    val chessProgress: Flow<ChallengeProgress>
    suspend fun chessPuzzle(date: LocalDate): ChessPuzzle
    suspend fun updateChess(change: (ChallengeProgress) -> ChallengeProgress)
}
