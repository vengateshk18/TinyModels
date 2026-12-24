package com.ai.tinymodels.domain.games.chess

import kotlin.math.abs
import kotlin.math.sign

/** [points] is what players count when they compare captured pieces. */
enum class PieceKind(val letter: Char, val points: Int) {
    PAWN('p', 1), KNIGHT('n', 3), BISHOP('b', 3), ROOK('r', 5), QUEEN('q', 9), KING('k', 0);

    /** How a piece is kept on the board: 1 to 6, negative for Black. */
    internal val code: Int get() = ordinal + 1

    companion object {
        val PROMOTIONS = listOf(QUEEN, ROOK, BISHOP, KNIGHT)
        internal fun of(code: Int) = entries[abs(code) - 1]
    }
}

data class ChessPiece(val kind: PieceKind, val white: Boolean)

/** Squares count from a1 = 0 along the ranks to h8 = 63. */
object Squares {
    fun of(file: Int, rank: Int) = rank * 8 + file
    fun file(square: Int) = square and 7
    fun rank(square: Int) = square shr 3
    fun name(square: Int) = "${'a' + file(square)}${rank(square) + 1}"
    fun parse(text: String): Int? =
        if (text.length == 2 && text[0] in 'a'..'h' && text[1] in '1'..'8') of(text[0] - 'a', text[1] - '1') else null
}

/** A move from square to square. Castling is the king's move of two squares. */
data class ChessMove(val from: Int, val to: Int, val promotion: PieceKind? = null) {
    val uci: String get() = Squares.name(from) + Squares.name(to) + (promotion?.letter ?: "")

    internal fun pack(): Int = from or (to shl 6) or ((promotion?.code ?: 0) shl 12)

    internal companion object {
        fun unpack(bits: Int) = ChessMove(bits and 63, (bits shr 6) and 63, (bits shr 12).takeIf { it != 0 }?.let(PieceKind::of))
    }
}

/** One moment of a game. Never changes: [play] gives the next one. */
class ChessPosition private constructor(
    internal val board: ByteArray,
    val whiteToMove: Boolean,
    internal val castling: Int,
    /** The square a pawn has just jumped over, or -1. */
    val enPassant: Int,
    val halfmoveClock: Int,
    val moveNumber: Int,
    internal val whiteKing: Int,
    internal val blackKing: Int
) {
    operator fun get(square: Int): ChessPiece? =
        board[square].toInt().let { if (it == 0) null else ChessPiece(PieceKind.of(it), it > 0) }

    val inCheck: Boolean by lazy { attacked(kingSquare(whiteToMove), byWhite = !whiteToMove) }

    fun kingSquare(white: Boolean) = if (white) whiteKing else blackKing

    fun mayCastle(white: Boolean, kingSide: Boolean): Boolean = castling and right(white, kingSide) != 0

    private val legal: List<ChessMove> by lazy {
        val buffer = IntArray(MAX_MOVES)
        List(moves(buffer, capturesOnly = false)) { ChessMove.unpack(buffer[it]) }
    }

    fun legalMoves(): List<ChessMove> = legal

    /** The legal move written as in "e2e4" or "a7a8q". */
    fun move(uci: String): ChessMove? = legal.firstOrNull { it.uci == uci }

    fun isCapture(move: ChessMove): Boolean =
        board[move.to].toInt() != 0 || move.to == enPassant && abs(board[move.from].toInt()) == PieceKind.PAWN.code

    fun play(move: ChessMove): ChessPosition = play(move.pack())

    /** Fills [out] with legal moves and returns how many there are. */
    internal fun moves(out: IntArray, capturesOnly: Boolean): Int {
        val candidates = IntArray(MAX_MOVES)
        val found = candidates(candidates, capturesOnly)
        var count = 0
        for (index in 0 until found) {
            val next = play(candidates[index])
            if (!next.attacked(next.kingSquare(whiteToMove), byWhite = !whiteToMove)) out[count++] = candidates[index]
        }
        return count
    }

    /** Like [moves], but the own king may still be left in check. */
    internal fun candidates(out: IntArray, capturesOnly: Boolean): Int {
        var count = 0
        val own = if (whiteToMove) 1 else -1
        for (from in 0 until 64) {
            val piece = board[from].toInt()
            if (piece * own <= 0) continue
            val file = from and 7
            val rank = from shr 3
            when (abs(piece)) {
                1 -> {
                    val last = if (whiteToMove) 7 else 0
                    fun pawn(to: Int) {
                        if (to shr 3 == last) for (kind in PROMOTION_CODES) out[count++] = from or (to shl 6) or (kind shl 12)
                        else out[count++] = from or (to shl 6)
                    }
                    val ahead = from + 8 * own
                    if (ahead in 0..63) {
                        if (board[ahead].toInt() == 0 && (!capturesOnly || ahead shr 3 == last)) {
                            pawn(ahead)
                            if (!capturesOnly && rank == (if (whiteToMove) 1 else 6) && board[ahead + 8 * own].toInt() == 0) out[count++] = from or ((ahead + 8 * own) shl 6)
                        }
                        if (file > 0 && takes(ahead - 1, own)) pawn(ahead - 1)
                        if (file < 7 && takes(ahead + 1, own)) pawn(ahead + 1)
                    }
                }
                2, 6 -> {
                    val steps = if (abs(piece) == 2) KNIGHT_STEPS else KING_STEPS
                    for (index in steps.indices step 2) {
                        val f = file + steps[index]; val r = rank + steps[index + 1]
                        if (f !in 0..7 || r !in 0..7) continue
                        val target = board[r * 8 + f] * own
                        if (target < 0 || target == 0 && !capturesOnly) out[count++] = from or ((r * 8 + f) shl 6)
                    }
                    if (abs(piece) == 6 && !capturesOnly) count = castle(out, count, from)
                }
                else -> {
                    // Bishops use the second half of the directions, rooks the first.
                    val start = if (abs(piece) == 3) 8 else 0
                    val end = if (abs(piece) == 4) 8 else 16
                    for (index in start until end step 2) {
                        var f = file + SLIDES[index]; var r = rank + SLIDES[index + 1]
                        while (f in 0..7 && r in 0..7) {
                            val target = board[r * 8 + f] * own
                            if (target > 0) break
                            if (target < 0 || !capturesOnly) out[count++] = from or ((r * 8 + f) shl 6)
                            if (target < 0) break
                            f += SLIDES[index]; r += SLIDES[index + 1]
                        }
                    }
                }
            }
        }
        return count
    }

    private fun takes(to: Int, own: Int) = board[to] * own < 0 || to == enPassant

    private fun castle(out: IntArray, start: Int, king: Int): Int {
        var count = start
        val home = if (whiteToMove) 4 else 60
        if (king != home || castling and (if (whiteToMove) 3 else 12) == 0 || attacked(home, !whiteToMove)) return count
        fun free(vararg squares: Int) = squares.all { board[it].toInt() == 0 }
        // The last square is checked like every other move.
        if (mayCastle(whiteToMove, true) && free(home + 1, home + 2) && !attacked(home + 1, !whiteToMove)) out[count++] = home or ((home + 2) shl 6)
        if (mayCastle(whiteToMove, false) && free(home - 1, home - 2, home - 3) && !attacked(home - 1, !whiteToMove)) out[count++] = home or ((home - 2) shl 6)
        return count
    }

    internal fun attacked(square: Int, byWhite: Boolean): Boolean {
        if (square < 0) return false
        val by = if (byWhite) 1 else -1
        val file = square and 7
        val rank = square shr 3
        val pawnRank = rank - by
        if (pawnRank in 0..7) {
            if (file > 0 && board[pawnRank * 8 + file - 1].toInt() == by) return true
            if (file < 7 && board[pawnRank * 8 + file + 1].toInt() == by) return true
        }
        for (index in KNIGHT_STEPS.indices step 2) {
            val f = file + KNIGHT_STEPS[index]; val r = rank + KNIGHT_STEPS[index + 1]
            if (f in 0..7 && r in 0..7 && board[r * 8 + f] * by == 2) return true
        }
        for (index in SLIDES.indices step 2) {
            var f = file + SLIDES[index]; var r = rank + SLIDES[index + 1]
            var near = true
            while (f in 0..7 && r in 0..7) {
                val piece = board[r * 8 + f] * by
                if (piece != 0) {
                    if (piece == 5 || piece == (if (index < 8) 4 else 3) || near && piece == 6) return true
                    break
                }
                near = false
                f += SLIDES[index]; r += SLIDES[index + 1]
            }
        }
        return false
    }

    internal fun play(bits: Int): ChessPosition {
        val from = bits and 63
        val to = (bits shr 6) and 63
        val promotion = bits shr 12
        val next = board.copyOf()
        val piece = board[from].toInt()
        val kind = abs(piece)
        val own = piece.sign
        val capture = board[to].toInt() != 0
        next[from] = 0
        next[to] = (if (promotion != 0) promotion * own else piece).toByte()
        if (kind == 1 && to == enPassant && !capture) next[to - 8 * own] = 0
        if (kind == 6 && abs(to - from) == 2) {
            val kingSide = to > from
            next[if (kingSide) to + 1 else to - 2] = 0
            next[if (kingSide) to - 1 else to + 1] = (4 * own).toByte()
        }
        return ChessPosition(
            next, !whiteToMove, castling and KEEPS[from] and KEEPS[to],
            if (kind == 1 && abs(to - from) == 16) (from + to) / 2 else -1,
            if (kind == 1 || capture) 0 else halfmoveClock + 1,
            if (whiteToMove) moveNumber else moveNumber + 1,
            if (piece == 6) to else whiteKing, if (piece == -6) to else blackKing
        )
    }

    /** The move as players write it, such as "Nbd7", "exd6" or "a8=Q+". */
    fun san(move: ChessMove): String {
        val kind = PieceKind.of(board[move.from].toInt())
        val next = play(move)
        val text = when {
            kind == PieceKind.KING && abs(move.to - move.from) == 2 -> if (move.to > move.from) "O-O" else "O-O-O"
            kind == PieceKind.PAWN -> (if (isCapture(move)) "${'a' + Squares.file(move.from)}x" else "") + Squares.name(move.to) +
                (move.promotion?.let { "=" + it.letter.uppercaseChar() } ?: "")
            else -> {
                val rivals = legal.filter { it.to == move.to && it.from != move.from && board[it.from] == board[move.from] }
                val origin = when {
                    rivals.isEmpty() -> ""
                    rivals.none { Squares.file(it.from) == Squares.file(move.from) } -> Squares.name(move.from).take(1)
                    rivals.none { Squares.rank(it.from) == Squares.rank(move.from) } -> Squares.name(move.from).drop(1)
                    else -> Squares.name(move.from)
                }
                kind.letter.uppercase() + origin + (if (isCapture(move)) "x" else "") + Squares.name(move.to)
            }
        }
        return text + if (!next.inCheck) "" else if (next.legalMoves().isEmpty()) "#" else "+"
    }

    /** Equal for positions that count as the same one when a game repeats itself. */
    internal val repetitionKey: String by lazy {
        val takes = enPassant >= 0 && legal.any { it.to == enPassant && abs(board[it.from].toInt()) == 1 }
        placement() + (if (whiteToMove) 'w' else 'b') + castling + (if (takes) enPassant else "")
    }

    private fun placement(): String = buildString {
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val piece = board[rank * 8 + file].toInt()
                if (piece == 0) { empty++; continue }
                if (empty > 0) append(empty)
                empty = 0
                append(PieceKind.of(piece).letter.let { if (piece > 0) it.uppercaseChar() else it })
            }
            if (empty > 0) append(empty)
            if (rank > 0) append('/')
        }
    }

    fun fen(): String {
        val rights = buildString {
            for ((white, kingSide, letter) in RIGHTS) if (mayCastle(white, kingSide)) append(letter)
        }.ifEmpty { "-" }
        return "${placement()} ${if (whiteToMove) 'w' else 'b'} $rights ${if (enPassant < 0) "-" else Squares.name(enPassant)} $halfmoveClock $moveNumber"
    }

    override fun equals(other: Any?) = other is ChessPosition && other.fen() == fen()
    override fun hashCode() = board.contentHashCode()
    override fun toString() = fen()

    companion object {
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

        /** No position has more than 218 moves. */
        internal const val MAX_MOVES = 256
        private val PROMOTION_CODES = intArrayOf(5, 4, 3, 2)
        private val KNIGHT_STEPS = intArrayOf(1, 2, 2, 1, 2, -1, 1, -2, -1, -2, -2, -1, -2, 1, -1, 2)
        private val KING_STEPS = intArrayOf(1, 0, 1, 1, 0, 1, -1, 1, -1, 0, -1, -1, 0, -1, 1, -1)
        private val SLIDES = intArrayOf(1, 0, -1, 0, 0, 1, 0, -1, 1, 1, 1, -1, -1, 1, -1, -1)
        private val RIGHTS = listOf(Triple(true, true, 'K'), Triple(true, false, 'Q'), Triple(false, true, 'k'), Triple(false, false, 'q'))

        private fun right(white: Boolean, kingSide: Boolean) = (if (white) 1 else 4) shl (if (kingSide) 0 else 1)

        /** Castling rights that survive a move from or to a square. */
        private val KEEPS = IntArray(64) { 15 }.also {
            it[0] = 13; it[7] = 14; it[4] = 12; it[56] = 7; it[63] = 11; it[60] = 3
        }

        val START: ChessPosition = fromFen(START_FEN)

        fun fromFen(fen: String): ChessPosition {
            val parts = fen.trim().split(' ')
            val board = ByteArray(64)
            val ranks = parts[0].split('/')
            require(ranks.size == 8) { "Eight ranks are needed" }
            ranks.forEachIndexed { index, row ->
                var file = 0
                for (letter in row) {
                    if (letter.isDigit()) file += letter - '0'
                    else {
                        val kind = PieceKind.entries.first { it.letter == letter.lowercaseChar() }
                        board[(7 - index) * 8 + file++] = (if (letter.isUpperCase()) kind.code else -kind.code).toByte()
                    }
                }
                require(file == 8) { "A rank has eight squares" }
            }
            val rights = parts.getOrElse(2) { "-" }
            return ChessPosition(
                board, parts.getOrElse(1) { "w" } == "w", RIGHTS.filter { it.third in rights }.sumOf { right(it.first, it.second) },
                Squares.parse(parts.getOrElse(3) { "-" }) ?: -1, parts.getOrNull(4)?.toIntOrNull() ?: 0, parts.getOrNull(5)?.toIntOrNull() ?: 1,
                board.indexOf(6), board.indexOf(-6)
            )
        }
    }
}
