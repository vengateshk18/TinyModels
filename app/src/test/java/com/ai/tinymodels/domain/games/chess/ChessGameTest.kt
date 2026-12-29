package com.ai.tinymodels.domain.games.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessGameTest {
    private fun game(moves: String, white: Boolean = true) = ChessGame.restore(white, moves)

    @Test
    fun `games end the way the rules say`() {
        assertEquals(ChessResult.IN_PROGRESS, game("e2e4").result)
        assertEquals("Fool's mate", ChessResult.BLACK_WINS, game("f2f3 e7e5 g2g4 d8h4").result)
        assertEquals("Scholar's mate", ChessResult.WHITE_WINS, game("e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7").result)
        val stalemate = "e2e3 a7a5 d1h5 a8a6 h5a5 h7h5 h2h4 a6h6 a5c7 f7f6 c7d7 e8f7 d7b7 d8d3 b7b8 d3h7 b8c8 f7g6 c8e6"
        assertEquals(ChessResult.STALEMATE, game(stalemate).result)
    }

    @Test
    fun `the same position three times is a draw`() {
        val there = "g1f3 g8f6 f3g1 f6g8"
        assertEquals(ChessResult.IN_PROGRESS, game(there).result)
        assertEquals(ChessResult.REPETITION, game("$there $there").result)
    }

    @Test
    fun `lonely kings and fifty quiet moves are draws`() {
        fun ends(fen: String) = ChessGame.resultOf(ChessPosition.fromFen(fen))
        assertEquals(ChessResult.NOT_ENOUGH_PIECES, ends("8/8/4k3/8/8/4K3/8/8 w - - 0 1"))
        assertEquals(ChessResult.NOT_ENOUGH_PIECES, ends("8/8/4k3/8/8/4KB2/8/8 w - - 0 1"))
        assertEquals("Bishops of one colour", ChessResult.NOT_ENOUGH_PIECES, ends("8/8/4kb2/8/8/4K3/7B/8 w - - 0 1"))
        assertEquals(ChessResult.IN_PROGRESS, ends("8/8/4k3/8/8/4KP2/8/8 w - - 0 1"))
        assertEquals(ChessResult.IN_PROGRESS, ends("8/8/4kn2/8/8/4KN2/8/8 w - - 0 1"))
        assertEquals(ChessResult.FIFTY_MOVES, ends("8/8/4k3/8/8/4KR2/8/8 w - - 100 90"))
        assertEquals("Mate counts first", ChessResult.WHITE_WINS, ends("R5k1/5ppp/8/8/8/8/8/6K1 b - - 100 90"))
    }

    @Test
    fun `saved games come back exactly`() {
        val game = game("e2e4 c7c5 g1f3")
        assertEquals("e2e4 c7c5 g1f3", game.encode())
        assertEquals(listOf("e4", "c5", "Nf3"), game.sans)
        assertEquals(game.position.fen(), ChessGame.restore(true, game.encode()).position.fen())
        assertThrows(IllegalArgumentException::class.java) { game("e2e4 e2e4") }
        assertEquals("", ChessGame.start(false).encode())
    }

    @Test
    fun `whose turn it is depends on the side the player chose`() {
        assertTrue(ChessGame.start(humanWhite = true).humanTurn)
        assertFalse(ChessGame.start(humanWhite = false).humanTurn)
        assertTrue(game("e2e4", white = false).humanTurn)
    }

    @Test
    fun `resigning is saved and cannot be played on`() {
        val gone = game("e2e4 e7e5").resign()
        assertEquals("Black wins when White gives up", ChessResult.BLACK_WINS, gone.result)
        assertTrue(gone.resigned)
        assertEquals(gone, ChessGame.restore(true, gone.encode()))
        assertNull(gone.play("g1f3"))
    }

    @Test
    fun `taking back removes the model's answer too`() {
        val game = game("e2e4 e7e5 g1f3 b8c6")
        assertEquals("e2e4 e7e5", game.takeBack()?.encode())
        assertEquals("While the model thinks only the own move goes", "e2e4 e7e5", game("e2e4 e7e5 g1f3").takeBack()?.encode())
        assertNull("Nothing of the player's is on the board yet", game("e2e4", white = false).takeBack())
        assertNull(ChessGame.start(true).takeBack())
    }

    @Test
    fun `captured pieces and the lead are counted`() {
        val game = game("e2e4 d7d5 e4d5 d8d5 b1c3 d5a2 c3a2")
        assertEquals(listOf(PieceKind.QUEEN, PieceKind.PAWN), game.capturedBy(white = true))
        assertEquals(listOf(PieceKind.PAWN, PieceKind.PAWN), game.capturedBy(white = false))
        assertEquals(9 + 1 - 2, game.lead(white = true))
    }

    @Test
    fun `a promoted pawn is not a captured one`() {
        val position = ChessPosition.fromFen("8/P6k/8/8/8/8/8/K7 w - - 0 1")
        val game = ChessGame.from(position, humanWhite = true).play("a7a8q")!!
        assertEquals(emptyList<PieceKind>(), game.capturedBy(white = false))
    }

    @Test
    fun `an earlier moment can be looked at without changing the game`() {
        val game = ChessGame.restore(true, "e2e4 d7d5 e4d5 d8d5")
        assertEquals("e2e4 d7d5", game.at(2).encode())
        assertEquals("before the capture", 0, game.at(2).capturedBy(true).size)
        assertEquals("", game.at(0).encode())
        assertEquals(game, game.at(99))
        assertEquals("", game.at(-1).encode())
        assertEquals("giving up is not part of an earlier moment", ChessResult.IN_PROGRESS, game.resign().at(2).result)
        assertEquals("the end stays the end", game.resign(), game.resign().at(4))
    }
}
