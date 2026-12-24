package com.ai.tinymodels.domain.games.chess

import com.ai.tinymodels.domain.games.MoveNote
import com.ai.tinymodels.domain.games.RatedMove
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessEngineTest {
    private fun rate(fen: String, depth: Int = 3) = ChessEngine(depth).rate(ChessPosition.fromFen(fen))
    private val RatedMove.uci get() = ChessMove.unpack(move).uci

    @Test
    fun `it sees mate in one and says so`() {
        val best = rate("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4").first()
        assertEquals("h5f7", best.uci)
        assertEquals(MoveNote.WINS_NOW, best.note)
    }

    @Test
    fun `it finds a mate in two`() {
        val best = rate("6k1/5ppp/8/8/8/8/5PPP/1R2R1K1 w - - 0 1", depth = 3).first()
        assertTrue(best.note == MoveNote.WINS_NOW || best.note == MoveNote.WINNING)
        val two = rate("7k/8/8/8/8/1R6/R7/K7 w - - 0 1", depth = 3)
        assertEquals("Rook to the seventh, then mate", MoveNote.WINNING, two.first().note)
    }

    @Test
    fun `it takes what hangs and does not give its queen away`() {
        assertEquals("e4d5", rate("4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1").first().uci)
        val moves = rate("4k3/2p1p3/3p4/8/8/3Q4/8/4K3 w - - 0 1")
        assertEquals(MoveNote.LOSING, moves.first { it.uci == "d3d6" }.note)
        assertTrue(moves.first().uci != "d3d6")
    }

    @Test
    fun `every legal move is rated once and the best comes first`() {
        val position = ChessPosition.START
        val rated = ChessEngine(2).rate(position)
        assertEquals(position.legalMoves().map { it.uci }.toSet(), rated.map { it.uci }.toSet())
        assertEquals(20, rated.size)
        assertEquals(rated.map { it.score }.sortedDescending(), rated.map { it.score })
        assertTrue(ChessEngine(2).rate(ChessPosition.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")).isEmpty())
    }

    @Test
    fun `when winning it avoids stalemate`() {
        val rated = rate("7k/8/6K1/8/8/8/8/5Q2 w - - 0 1")
        val stalemate = rated.first { it.uci == "f1f7" }
        assertTrue(stalemate.score < rated.first().score)
        assertTrue(rated.first().note == MoveNote.WINS_NOW)
    }

    @Test
    fun `a search stays inside its budget`() {
        val start = System.nanoTime()
        ChessEngine(depth = 12, budget = 40_000).rate(ChessPosition.fromFen("r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10"))
        assertTrue("took ${(System.nanoTime() - start) / 1_000_000} ms", System.nanoTime() - start < 5_000_000_000)
    }
}
