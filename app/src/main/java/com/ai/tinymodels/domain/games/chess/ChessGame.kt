package com.ai.tinymodels.domain.games.chess

import com.ai.tinymodels.domain.games.GameOutcome

enum class ChessResult {
    IN_PROGRESS, WHITE_WINS, BLACK_WINS, STALEMATE, REPETITION, FIFTY_MOVES, NOT_ENOUGH_PIECES;

    val isDraw: Boolean get() = ordinal >= STALEMATE.ordinal
}

/** A game between the player and the model. Never changes: every move gives a new one. */
class ChessGame private constructor(
    val humanWhite: Boolean,
    /** All positions, the start first. */
    val positions: List<ChessPosition>,
    val moves: List<ChessMove>,
    val resigned: Boolean
) {
    val position: ChessPosition get() = positions.last()
    val lastMove: ChessMove? get() = moves.lastOrNull()
    val humanTurn: Boolean get() = position.whiteToMove == humanWhite

    val result: ChessResult by lazy {
        when {
            resigned -> if (humanWhite) ChessResult.BLACK_WINS else ChessResult.WHITE_WINS
            else -> resultOf(position).takeIf { it != ChessResult.IN_PROGRESS }
                ?: if (positions.count { it.repetitionKey == position.repetitionKey } >= 3) ChessResult.REPETITION else ChessResult.IN_PROGRESS
        }
    }

    /** The moves as players write them. */
    val sans: List<String> by lazy { moves.mapIndexed { index, move -> positions[index].san(move) } }

    val humanWins: Boolean get() = result == (if (humanWhite) ChessResult.WHITE_WINS else ChessResult.BLACK_WINS)

    fun play(uci: String): ChessGame? = position.move(uci)?.let(::play)

    fun play(move: ChessMove): ChessGame? {
        if (result != ChessResult.IN_PROGRESS || move !in position.legalMoves()) return null
        return ChessGame(humanWhite, positions + position.play(move), moves + move, false)
    }

    fun resign(): ChessGame = if (result == ChessResult.IN_PROGRESS) ChessGame(humanWhite, positions, moves, true) else this

    /** The board as it was after [ply] moves, only to look at. */
    fun at(ply: Int): ChessGame =
        if (ply >= moves.size) this else ChessGame(humanWhite, positions.take(ply.coerceAtLeast(0) + 1), moves.take(ply.coerceAtLeast(0)), false)

    /** Before the player's last move, or null when there is none. */
    fun takeBack(): ChessGame? {
        val back = moves.indices.lastOrNull { positions[it].whiteToMove == humanWhite } ?: return null
        return ChessGame(humanWhite, positions.take(back + 1), moves.take(back), false)
    }

    /** What one side has taken, the most valuable first. */
    fun capturedBy(white: Boolean): List<PieceKind> = moves.indices.mapNotNull { index ->
        val before = positions[index]
        if (before.whiteToMove != white || !before.isCapture(moves[index])) null
        else before[moves[index].to]?.kind ?: PieceKind.PAWN
    }.sortedByDescending { it.ordinal }

    /** How many points one side is ahead on the board; negative when it is behind. */
    fun lead(white: Boolean): Int = (0..63).sumOf { square ->
        position[square]?.let { if (it.white == white) it.kind.points else -it.kind.points } ?: 0
    }

    fun encode(): String = (moves.map { it.uci } + if (resigned) listOf(RESIGNED) else emptyList()).joinToString(" ")

    override fun equals(other: Any?) = other is ChessGame && other.humanWhite == humanWhite && other.encode() == encode()
    override fun hashCode() = encode().hashCode()

    companion object {
        private const val RESIGNED = "resigned"

        fun start(humanWhite: Boolean) = from(ChessPosition.START, humanWhite)

        internal fun from(position: ChessPosition, humanWhite: Boolean) = ChessGame(humanWhite, listOf(position), emptyList(), false)

        /** Throws [IllegalArgumentException] when the text is not a legal game. */
        fun restore(humanWhite: Boolean, text: String): ChessGame =
            text.split(' ').filter(String::isNotBlank).fold(start(humanWhite)) { game, word ->
                if (word == RESIGNED) game.resign() else requireNotNull(game.play(word)) { "Not a legal move: $word" }
            }

        /** What a single position says about the end of the game. */
        fun resultOf(position: ChessPosition): ChessResult = when {
            position.legalMoves().isEmpty() ->
                if (!position.inCheck) ChessResult.STALEMATE else if (position.whiteToMove) ChessResult.BLACK_WINS else ChessResult.WHITE_WINS
            position.halfmoveClock >= 100 -> ChessResult.FIFTY_MOVES
            cannotMate(position) -> ChessResult.NOT_ENOUGH_PIECES
            else -> ChessResult.IN_PROGRESS
        }

        private fun cannotMate(position: ChessPosition): Boolean {
            val left = (0..63).filter { position[it] != null && position[it]?.kind != PieceKind.KING }
            if (left.isEmpty()) return true
            if (left.any { position[it]!!.kind !in listOf(PieceKind.KNIGHT, PieceKind.BISHOP) }) return false
            // One light piece, or only bishops that all stand on squares of the same colour.
            return left.size == 1 || left.all { position[it]!!.kind == PieceKind.BISHOP } &&
                left.map { (Squares.file(it) + Squares.rank(it)) % 2 }.distinct().size == 1
        }
    }
}

/** The game from the player's point of view. */
val ChessGame.outcome: GameOutcome
    get() = when {
        result == ChessResult.IN_PROGRESS -> GameOutcome.IN_PROGRESS
        result.isDraw -> GameOutcome.DRAW
        humanWins -> GameOutcome.WIN
        else -> GameOutcome.LOSS
    }
