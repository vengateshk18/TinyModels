package com.ai.tinymodels.domain.games.chess

import com.ai.tinymodels.domain.games.GameLevel
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessModelTest {
    private fun prompt(fen: String) = ChessTokens.prompt(ChessPosition.fromFen(fen))

    @Test
    fun `the model's file is recognised by its name in any size`() {
        assertTrue(ChessModel.isChessModel("LFM2.5-230M-Chess.Q4_K_M.gguf"))
        assertTrue(ChessModel.isChessModel("some/folder/lfm2.5-230m-chess-q8_0.gguf"))
        assertFalse(ChessModel.isChessModel("LFM2.5-230M_int4.litertlm"))
        assertFalse(ChessModel.isChessModel("gemma-3-270m-chess.Q8_0.gguf"))
        assertTrue(ChessModel.isChessModel(ChessModel.FILE_NAME))
    }

    @Test
    fun `tokens match the model's own table`() {
        assertEquals(64_402, ChessTokens.move("a1a2"))
        assertEquals(64_426, ChessTokens.move("a2a1b"))
        assertEquals(64_429, ChessTokens.move("a2a1r"))
        assertEquals(64_440, ChessTokens.move("a2b1r"))
        assertEquals(66_369, ChessTokens.move("h8h7"))
        assertEquals(66_440, ChessTokens.VALUES.first())
        assertEquals(66_503, ChessTokens.VALUES.last())
        assertEquals(64, ChessTokens.VALUES.size)
    }

    @Test
    fun `a position becomes eighty tokens from the top left corner on`() {
        val start = prompt(ChessPosition.START_FEN)
        assertEquals(80, start.size)
        assertEquals("start of a position", 66_504, start[0])
        // Black's rook, knight, bishop, queen, king: r n b q k
        assertArrayEquals(intArrayOf(66_381, 66_379, 66_380, 66_382, 66_383), start.copyOfRange(1, 6))
        assertEquals("White's king's rook ends the board", 66_375, start[64])
        // White to move, all castling, no en passant, clock 0, no repetition, then the history.
        assertArrayEquals(intArrayOf(66_384, 66_401, 66_402, 66_411, 66_437, 66_505), start.copyOfRange(65, 71))
        assertTrue("An empty history", start.copyOfRange(71, 79).all { it == 66_370 })
        assertEquals("asks for the evaluation", 66_506, start[79])
    }

    @Test
    fun `castling, clock and side are told apart`() {
        fun state(fen: String) = prompt(fen).copyOfRange(65, 69).toList()
        assertEquals(listOf(66_385, 66_390 + 1, 66_402, 66_411 + 7), state("r3k3/8/8/8/8/8/8/R3K3 b Qq - 30 40"))
        assertEquals("The clock ends at 25", 66_411 + 25, state("4k3/8/8/8/8/8/8/R3K3 w - - 140 90")[3])
        assertEquals("Only when a pawn can really take", 66_402, state("4k3/8/8/8/4P3/8/8/4K3 b - e3 0 1")[2])
        assertEquals("file e", 66_403 + 4, state("4k3/8/8/8/3pP3/8/8/4K3 b - e3 0 1")[2])
    }

    /** Believes in [favourite] and gives every position the chance [value] says. */
    private class FakeMind(val favourite: List<String>, val value: (IntArray) -> Int = { 32 }) : ChessMind {
        var rows = 0
        override suspend fun read(rows: List<IntArray>, wanted: IntArray): List<FloatArray> = rows.map { row ->
            this.rows++
            if (wanted.contentEquals(ChessTokens.VALUES)) FloatArray(64) { if (it == value(row)) 10f else 0f }
            else FloatArray(wanted.size) { index -> favourite.indexOfFirst { ChessTokens.move(it) == wanted[index] }.let { if (it < 0) 0f else 12f - 2 * it } }
        }
    }

    private suspend fun play(mind: ChessMind, fen: String, level: GameLevel) =
        ChessThinker(mind, Random(7)).choose(ChessGame.from(ChessPosition.fromFen(fen), humanWhite = false), level)

    @Test
    fun `only legal moves are asked for, so an illegal one can never be played`() = runTest {
        val choice = play(FakeMind(listOf("e2e5", "e2e4")), ChessPosition.START_FEN, GameLevel.MEDIUM)
        assertEquals("e2e4", choice.move.uci)
    }

    @Test
    fun `the winning chance is told from the side to move`() = runTest {
        val choice = play(FakeMind(listOf("e2e4")) { 48 }, ChessPosition.START_FEN, GameLevel.MEDIUM)
        assertEquals(.75f, choice.winChance, .05f)
    }

    @Test
    fun `a blunder is stopped on hard and allowed on medium`() = runTest {
        // The queen would be lost on d6.
        val fen = "4k3/2p1p3/3p4/8/8/3Q4/8/4K3 w - - 0 1"
        assertEquals("d3d6", play(FakeMind(listOf("d3d6", "d3e4")), fen, GameLevel.MEDIUM).move.uci)
        for (level in listOf(GameLevel.HARD, GameLevel.MASTER)) assertNotEquals("d3d6", play(FakeMind(listOf("d3d6", "d3e4")), fen, level).move.uci)
    }

    @Test
    fun `a mate in one is never missed on hard`() = runTest {
        val fen = "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4"
        assertEquals("h5f7", play(FakeMind(listOf("h5e2")), fen, GameLevel.HARD).move.uci)
    }

    @Test
    fun `master looks at the positions behind the moves`() = runTest {
        // The mind likes a3 as a move, but thinks little of Black's chances after e4.
        val afterE4 = ChessTokens.prompt(ChessPosition.START.let { it.play(it.move("e2e4")!!) })
        val mind = FakeMind(listOf("a2a3", "e2e4", "d2d4")) { if (it.contentEquals(afterE4)) 5 else 40 }
        assertEquals("e2e4", play(mind, ChessPosition.START_FEN, GameLevel.MASTER).move.uci)
        assertTrue("stays quick: ${mind.rows} positions", mind.rows <= 64)
    }

    @Test
    fun `easy plays legal moves of many kinds`() = runTest {
        val thinker = ChessThinker(FakeMind(listOf("e2e4")), Random(3))
        val game = ChessGame.start(humanWhite = false)
        val moves = (1..60).map { thinker.choose(game, GameLevel.EASY).move }
        assertTrue(moves.all { it in game.position.legalMoves() })
        assertTrue("varied: ${moves.toSet().size}", moves.toSet().size > 4)
    }

    @Test
    fun `a winning side does not run in circles`() = runTest {
        // White is far ahead; going back to e1 would make the position appear again.
        val game = ChessGame.from(ChessPosition.fromFen("4k3/8/8/8/8/8/8/R3K3 w - - 0 1"), humanWhite = false)
            .play("e1e2")!!.play("e8e7")!!.play("e2e1")!!.play("e7e8")!!
        val choice = ChessThinker(FakeMind(listOf("e1e2", "a1a7")) { 60 }, Random(1)).choose(game, GameLevel.HARD)
        assertNotEquals("e1e2", choice.move.uci)
    }
}
