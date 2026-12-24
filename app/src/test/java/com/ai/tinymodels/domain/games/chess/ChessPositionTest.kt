package com.ai.tinymodels.domain.games.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessPositionTest {
    private fun perft(position: ChessPosition, depth: Int): Long =
        if (depth == 0) 1 else position.legalMoves().let { moves -> if (depth == 1) moves.size.toLong() else moves.sumOf { perft(position.play(it), depth - 1) } }

    private fun counts(fen: String, vararg expected: Long) {
        val position = ChessPosition.fromFen(fen)
        expected.forEachIndexed { index, count -> assertEquals("depth ${index + 1} of $fen", count, perft(position, index + 1)) }
    }

    // Published node counts; one wrong rule anywhere changes them.
    @Test fun `start position`() = counts(ChessPosition.START_FEN, 20, 400, 8_902, 197_281)
    @Test fun `castling, pins and en passant`() = counts("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 48, 2_039, 97_862)
    @Test fun `en passant that would open a rank`() = counts("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 14, 191, 2_812, 43_238)
    @Test fun `promotions under attack`() = counts("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 6, 264, 9_467)
    @Test fun `promotion with capture of a rook`() = counts("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 44, 1_486, 62_379)
    @Test fun `quiet middle game`() = counts("r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10", 46, 2_079, 89_890)

    @Test
    fun `a position survives writing and reading`() {
        for (fen in listOf(ChessPosition.START_FEN, "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R b Kq - 3 17", "8/8/8/3pP3/8/8/8/K6k w - d6 0 40")) {
            assertEquals(fen, ChessPosition.fromFen(fen).fen())
        }
    }

    @Test
    fun `moves are read only when they are legal`() {
        val start = ChessPosition.START
        assertEquals("e2e4", start.move("e2e4")?.uci)
        assertNull(start.move("e2e5"))
        assertNull(start.move("nonsense"))
        val promotion = ChessPosition.fromFen("8/P6k/8/8/8/8/8/K7 w - - 0 1")
        assertEquals(listOf("a7a8b", "a7a8n", "a7a8q", "a7a8r"), promotion.legalMoves().map { it.uci }.filter { it.startsWith("a7") }.sorted())
        assertEquals(PieceKind.KNIGHT, promotion.move("a7a8n")?.promotion)
    }

    @Test
    fun `check is noticed for both sides`() {
        assertTrue(ChessPosition.fromFen("4k3/8/8/8/8/8/4R3/4K3 b - - 0 1").inCheck)
        assertFalse(ChessPosition.fromFen("4k3/4p3/8/8/8/8/4R3/4K3 b - - 0 1").inCheck)
        assertTrue(ChessPosition.fromFen("4k3/8/8/8/8/3n4/8/4K3 w - - 0 1").inCheck)
    }

    @Test
    fun `moves are written the way players write them`() {
        fun san(fen: String, uci: String) = ChessPosition.fromFen(fen).let { it.san(it.move(uci)!!) }
        assertEquals("e4", san(ChessPosition.START_FEN, "e2e4"))
        assertEquals("Nf3", san(ChessPosition.START_FEN, "g1f3"))
        val castle = "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1"
        assertEquals("O-O", san(castle, "e1g1")); assertEquals("O-O-O", san(castle, "e1c1"))
        assertEquals("exd6", san("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1", "e5d6"))
        assertEquals("a8=Q+", san("7k/P7/8/8/8/8/8/K7 w - - 0 1", "a7a8q"))
        assertEquals("Rad1", san("4k3/8/8/8/8/8/4K3/R6R w - - 0 1", "a1d1"))
        assertEquals("R1a3", san("4k3/8/8/R7/8/8/4K3/R7 w - - 0 1", "a1a3"))
        assertEquals("Qh4e1", san("6K1/8/8/8/4Q2Q/8/k7/7Q w - - 0 1", "h4e1"))
        assertEquals("Qxf7#", san("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4", "h5f7"))
    }
}
