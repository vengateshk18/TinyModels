package com.ai.tinymodels.domain.games.chess

import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GuidedChoice
import com.ai.tinymodels.domain.games.GuidedPrompt
import com.ai.tinymodels.domain.games.MovePolicy
import com.ai.tinymodels.domain.games.RatedMove
import com.ai.tinymodels.domain.games.XoOpponent
import kotlin.math.exp
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** The model's move, its own chance to win, and what it says about it, if it can talk. */
data class ChessReply(val move: ChessMove, val winChance: Float, val says: String?)

/** Asks the chess model directly, and any chat model through the calculator's best options. */
class ChooseChessMove(
    private val opponent: XoOpponent, private val mind: ChessMind, private val random: Random, private val calculating: CoroutineDispatcher
) {
    suspend operator fun invoke(model: GameModelFile, game: ChessGame, level: GameLevel): ChessReply? {
        if (game.result != ChessResult.IN_PROGRESS) return null
        if (model == ChessModel.FILE) return withContext(calculating) {
            ChessThinker(mind, random).choose(game, level).let { ChessReply(it.move, it.winChance, null) }
        }
        val rated = withContext(calculating) { ChessEngine.forLevel(level).rate(game.position) }
        val options = MovePolicy.options(level, rated, random)
        val answer = opponent.respond(model, ChessPrompt.guided(game, level, options), analysis = false)
        val move = GuidedChoice.settle(level, rated, options, answer)
        return ChessReply(ChessMove.unpack(move.move), chance(rated.first { it.move == move.move }.score), move.why)
    }

    /** The calculator's best move for the side to move. */
    suspend fun best(game: ChessGame): ChessMove? = withContext(calculating) {
        ChessEngine(depth = 4).rate(game.position).firstOrNull()?.let { ChessMove.unpack(it.move) }
    }

    /** A pawn is worth a little, a rook nearly everything. */
    private fun chance(score: Int): Float = (1 / (1 + exp(-score / 260.0))).toFloat()
}

object ChessPrompt {
    fun guided(game: ChessGame, level: GameLevel, options: List<RatedMove>): String = buildString {
        appendLine("You play chess as ${if (game.position.whiteToMove) "White" else "Black"}.")
        appendLine("Position (FEN): ${game.position.fen()}")
        if (game.sans.isNotEmpty()) appendLine("Last moves: ${game.sans.takeLast(6).joinToString(" ")}")
        append(GuidedPrompt.options(level, options) { game.position.san(ChessMove.unpack(it)) })
    }
}
