package com.ai.tinymodels.feature.games

import org.junit.Assert.assertFalse
import androidx.compose.ui.graphics.Color
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.domain.games.chess.Squares
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessPiecesTest {
    private fun placed(moves: String) = ChessGame.restore(true, moves).placedPieces()
    private fun List<PlacedPiece>.at(square: String) = firstOrNull { it.square == Squares.parse(square) }

    @Test
    fun `a piece keeps its identity while it moves, so it glides instead of jumping`() {
        val start = placed("")
        assertEquals(32, start.size)
        val pawn = start.at("e2")!!.id
        assertEquals(pawn, placed("e2e4").at("e4")!!.id)
        assertNull(placed("e2e4").at("e2"))
    }

    @Test
    fun `castling moves the rook too, and captures remove exactly one piece`() {
        val castled = placed("e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 e1g1")
        assertEquals(placed("").at("h1")!!.id, castled.at("f1")!!.id)
        assertEquals(PieceKind.KING, castled.at("g1")!!.kind)
        val passant = placed("e2e4 a7a6 e4e5 d7d5 e5d6")
        assertEquals(31, passant.size)
        assertNull("Taken in passing", passant.at("d5"))
    }

    @Test
    fun `a promoted pawn stays the same piece with a new shape`() {
        val moves = "h2h4 g7g5 h4g5 h7h6 g5h6 a7a6 h6h7 a6a5 h7g8q"
        val queen = placed(moves).at("g8")!!
        assertEquals(PieceKind.QUEEN, queen.kind)
        assertEquals(placed("").at("h2")!!.id, queen.id)
    }

    @Test
    fun `what is drawn is always what the rules say`() {
        val game = ChessGame.restore(true, "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3 e7e5 d4b3 c8e6 f2f3 f8e7 d1d2 e8g8 e1c1")
        val pieces = game.placedPieces()
        assertEquals(pieces.size, pieces.map { it.id }.toSet().size)
        for (square in 0..63) {
            val drawn = pieces.firstOrNull { it.square == square }
            assertEquals(Squares.name(square), game.position[square]?.let { it.kind to it.white }, drawn?.let { it.kind to it.white })
        }
        assertTrue(pieces.all { it.square in 0..63 })
    }

    @Test
    fun `squares are found from both sides of the board`() {
        assertEquals(Squares.parse("a1"), squareAt(0, 7, whiteBelow = true))
        assertEquals(Squares.parse("h8"), squareAt(0, 7, whiteBelow = false))
        for (square in 0..63) for (below in listOf(true, false)) boardCell(square, below).let { (column, row) -> assertEquals(square, squareAt(column, row, below)) }
    }

    @Test
    fun `dark pieces get a light rim only on dark backgrounds`() {
        assertTrue(needsRim(white = false, background = Color(0xFF1C2128)))
        assertFalse(needsRim(white = false, background = Color(0xFFE8ECF0)))
        assertFalse(needsRim(white = true, background = Color(0xFF1C2128)))
    }

    @Test
    fun `a quick quiet answer does not cut off the sparks of a capture`() {
        fun ChessGame.after(vararg moves: String) = moves.fold(this) { game, text -> game.play(game.position.legalMoves().first { game.position.san(it) == text })!! }
        val before = ChessGame.start(humanWhite = true).after("e4", "d5")
        val taken = before.after("exd5")
        val burst = nextBurst(null, before.moves.size, taken)
        assertEquals(CaptureSparks(taken.lastMove!!.to, white = false, move = 3), burst)
        assertEquals(burst, nextBurst(burst, 3, taken.after("Nf6")))
        // Not for a game that was opened, or a move that was taken back.
        assertNull(nextBurst(null, 0, taken))
        assertNull(nextBurst(null, 4, taken))
    }
}
