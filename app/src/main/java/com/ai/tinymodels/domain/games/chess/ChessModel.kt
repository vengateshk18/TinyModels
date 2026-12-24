package com.ai.tinymodels.domain.games.chess

import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.MoveNote
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.random.Random

/** LFM2.5-230M-Chess: a language model that reads boards and answers with a move instead of text. */
object ChessModel {
    const val MODEL_ID = "mradermacher/LFM2.5-230M-Chess-GGUF"
    const val FILE_NAME = "LFM2.5-230M-Chess.Q4_K_M.gguf"
    const val SIZE_BYTES = 154_240_256L
    const val NAME = "LFM2.5-230M-Chess"
    const val LICENSE_NAME = "LFM Open License v1.0"
    const val LICENSE_ASSET = "licenses/text-model/lfm-open-license-1.0.txt"
    const val PAGE_URL = "https://huggingface.co/mlabonne/LFM2.5-230M-Chess"

    /** How games refer to it. */
    val FILE = GameModelFile(MODEL_ID, FILE_NAME)

    /** Other chess models speak other formats, so the name has to match completely. */
    fun isChessModel(fileName: String): Boolean =
        fileName.substringAfterLast('/').let { it.startsWith(NAME, ignoreCase = true) && it.endsWith(".gguf", ignoreCase = true) }
}

/** The numbers the model uses for squares, moves and chances. */
object ChessTokens {
    private const val FIRST_MOVE = 64_402
    private const val NO_MOVE = 66_370
    private const val EMPTY_SQUARE = 66_371
    private const val WHITE_TO_MOVE = 66_384
    private const val CASTLING = 66_386
    private const val NO_EN_PASSANT = 66_402
    private const val CLOCK = 66_411
    private const val NOT_REPEATED = 66_437
    private const val POSITION = 66_504
    private const val HISTORY = 66_505
    private const val EVALUATE = 66_506
    const val BEST_MOVE = 66_507

    /** From certainly lost to certainly won, for the side to move. */
    val VALUES = IntArray(64) { 66_440 + it }

    /** Every move a piece could make on an empty board, in alphabetical order. */
    private val moves: Map<String, Int> by lazy {
        buildList {
            for (from in 0..63) for (to in 0..63) {
                val files = abs(Squares.file(from) - Squares.file(to))
                val ranks = abs(Squares.rank(from) - Squares.rank(to))
                if (from == to) continue
                val name = Squares.name(from) + Squares.name(to)
                if (files == 0 || ranks == 0 || files == ranks || files + ranks == 3) add(name)
                if (files <= 1 && (Squares.rank(from) == 6 && Squares.rank(to) == 7 || Squares.rank(from) == 1 && Squares.rank(to) == 0)) {
                    for (kind in PieceKind.PROMOTIONS) add(name + kind.letter)
                }
            }
        }.sorted().withIndex().associate { (index, name) -> name to FIRST_MOVE + index }
    }

    fun move(uci: String): Int = moves.getValue(uci)

    /** The model plays a little better without the history, so it stays empty. */
    fun prompt(position: ChessPosition): IntArray {
        val tokens = IntArray(80)
        var at = 0
        tokens[at++] = POSITION
        for (rank in 7 downTo 0) for (file in 0..7) {
            val piece = position.board[rank * 8 + file].toInt()
            tokens[at++] = EMPTY_SQUARE + if (piece >= 0) piece else 6 - piece
        }
        tokens[at++] = if (position.whiteToMove) WHITE_TO_MOVE else WHITE_TO_MOVE + 1
        tokens[at++] = CASTLING + listOf(true to true, true to false, false to true, false to false)
            .fold(0) { bits, (white, kingSide) -> bits * 2 + if (position.mayCastle(white, kingSide)) 1 else 0 }
        val square = position.enPassant
        val taker = if (position.whiteToMove) 1 else -1
        val takes = square >= 0 && listOf(-1, 1).any { side ->
            Squares.file(square) + side in 0..7 && position.board[square - 8 * taker + side].toInt() == taker
        }
        tokens[at++] = if (takes) NO_EN_PASSANT + 1 + Squares.file(square) else NO_EN_PASSANT
        tokens[at++] = CLOCK + (position.halfmoveClock / 4).coerceAtMost(25)
        tokens[at++] = NOT_REPEATED
        tokens[at++] = HISTORY
        repeat(8) { tokens[at++] = NO_MOVE }
        tokens[at] = EVALUATE
        return tokens
    }
}

/** Reads rows of tokens and says how strongly the model believes in each of the [wanted] next tokens. */
interface ChessMind {
    suspend fun read(rows: List<IntArray>, wanted: IntArray): List<FloatArray>
}

/** [winChance] belongs to the side that plays [move]. */
data class ChessChoice(val move: ChessMove, val winChance: Float)

/** Plays with the chess model. The higher levels look further and never drop a piece. */
class ChessThinker(private val mind: ChessMind, private val random: Random = Random.Default) {
    private class Thought(val winChance: Float, val moves: List<Pair<ChessMove, Float>>)

    suspend fun choose(game: ChessGame, level: GameLevel): ChessChoice {
        val position = game.position
        val thought = think(listOf(position)).single()
        val move = when (level) {
            // Often the first idea, sometimes anything: good company for a beginner.
            GameLevel.EASY -> if (random.nextFloat() < .22f) position.legalMoves().random(random) else sample(thought.moves, 1.25f)
            GameLevel.MEDIUM -> sample(thought.moves.take(4), .35f)
            GameLevel.HARD -> safe(game, thought, level).first().first
            GameLevel.MASTER -> lookAhead(position, safe(game, thought, level).take(ROOT_MOVES))
        }
        return ChessChoice(move, thought.winChance)
    }

    /** The side to move's chance to win, from 0 to 1. */
    suspend fun winChance(position: ChessPosition): Float = chances(listOf(position)).single()

    /** The model's favourites that do not lose something. Never empty. */
    private fun safe(game: ChessGame, thought: Thought, level: GameLevel): List<Pair<ChessMove, Float>> {
        val rated = ChessEngine.forLevel(level).rate(game.position).associateBy { ChessMove.unpack(it.move) }
        val best = rated.values.maxBy { it.score }
        if (best.note == MoveNote.WINS_NOW || best.note == MoveNote.WINNING) return listOf(ChessMove.unpack(best.move) to 1f)
        val sound = thought.moves.filter { (move, _) -> rated.getValue(move).score > best.score - if (level == GameLevel.MASTER) 60 else 110 }
            .ifEmpty { listOf(ChessMove.unpack(best.move) to 1f) }
        if (thought.winChance < .6f) return sound
        // Ahead: a position that was there before only helps the other side.
        return sound.filter { (move, _) -> game.position.play(move).let { next -> game.positions.none { it.repetitionKey == next.repetitionKey } } }.ifEmpty { sound }
    }

    /** Two moves deep: the answer that hurts most decides what a move is worth. */
    private suspend fun lookAhead(position: ChessPosition, moves: List<Pair<ChessMove, Float>>): ChessMove {
        if (moves.size == 1) return moves.single().first
        val next = moves.map { position.play(it.first) }
        val first = chances(next).map { 1 - it }
        val order = moves.indices.sortedByDescending { first[it] + .08f * moves[it].second }
        val deeper = order.take(DEEP_MOVES)
        val answers = think(deeper.map { next[it] })
        val replies = deeper.flatMapIndexed { index, move -> answers[index].moves.take(ANSWERS).map { move to next[move].play(it.first) } }
        val after = chances(replies.map { it.second })
        val worst = replies.indices.groupBy { replies[it].first }.mapValues { (_, rows) -> rows.minOf { after[it] } }
        return moves[deeper.maxBy { (worst[it] ?: first[it]) + first[it] * .5f + .08f * moves[it].second }].first
    }

    private suspend fun think(positions: List<ChessPosition>): List<Thought> {
        val prompts = positions.map(ChessTokens::prompt)
        val values = values(positions, prompts)
        val open = positions.indices.filter { positions[it].legalMoves().isNotEmpty() }
        val wanted = open.flatMap { positions[it].legalMoves() }.map { ChessTokens.move(it.uci) }.distinct().toIntArray()
        val rows = open.map { prompts[it] + intArrayOf(ChessTokens.VALUES[values[it].likeliest], ChessTokens.BEST_MOVE) }
        val beliefs = if (open.isEmpty()) emptyList() else mind.read(rows, wanted)
        val place = wanted.withIndex().associate { it.value to it.index }
        return positions.mapIndexed { index, position ->
            val row = open.indexOf(index)
            val legal = position.legalMoves()
            val chances = if (row < 0) FloatArray(0) else softmax(FloatArray(legal.size) { beliefs[row][place.getValue(ChessTokens.move(legal[it].uci))] })
            Thought(values[index].average, legal.indices.map { legal[it] to chances[it] }.sortedByDescending { it.second })
        }
    }

    private class Value(val average: Float, val likeliest: Int)

    private suspend fun chances(positions: List<ChessPosition>): List<Float> = values(positions, positions.map(ChessTokens::prompt)).map { it.average }

    /** Finished games are known, everything else is asked. */
    private suspend fun values(positions: List<ChessPosition>, prompts: List<IntArray>): List<Value> {
        val open = positions.indices.filter { ChessGame.resultOf(positions[it]) == ChessResult.IN_PROGRESS }
        val rows = if (open.isEmpty()) emptyList() else mind.read(open.map { prompts[it] }, ChessTokens.VALUES)
        return positions.indices.map { index ->
            when (val row = open.indexOf(index)) {
                -1 -> if (ChessGame.resultOf(positions[index]).isDraw) Value(.5f, 32) else Value(0f, 0)
                else -> softmax(rows[row]).let { chances ->
                    Value(chances.indices.sumOf { (it + .5) / 64 * chances[it] }.toFloat(), chances.indices.maxBy { chances[it] })
                }
            }
        }
    }

    private fun sample(moves: List<Pair<ChessMove, Float>>, heat: Float): ChessMove {
        val weights = moves.map { it.second.toDouble().pow(1.0 / heat) }
        var left = random.nextDouble() * weights.sum()
        for (index in moves.indices) {
            left -= weights[index]
            if (left <= 0) return moves[index].first
        }
        return moves.first().first
    }

    private fun softmax(values: FloatArray): FloatArray {
        val top = values.max()
        val powers = FloatArray(values.size) { exp(values[it] - top) }
        val sum = powers.sum()
        return FloatArray(values.size) { powers[it] / sum }
    }

    private companion object {
        const val ROOT_MOVES = 8
        const val DEEP_MOVES = 4
        const val ANSWERS = 5
    }
}
