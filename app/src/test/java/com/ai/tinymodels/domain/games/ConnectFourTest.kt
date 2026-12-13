package com.ai.tinymodels.domain.games

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectFourTest {
    @Test
    fun `discs stack from the bottom and turns alternate`() {
        val board = ConnectFourBoard.start(humanFirst = true)
        assertTrue(board.humanTurn)
        val next = board.play(3, human = true)!!
        assertFalse(next.humanTurn)
        assertNull(next.play(3, human = true))
        val stacked = next.play(3, human = false)!!
        assertEquals(true, stacked.owner(3, 0))
        assertEquals(false, stacked.owner(3, 1))
        assertEquals(2, stacked.height(3))
        assertEquals(3 to 1, stacked.lastMove)
    }

    @Test
    fun `a full column cannot be played`() {
        val board = ConnectFourBoard.restore(humanFirst = true, "000000")
        assertFalse(0 in board.availableColumns)
        assertNull(board.play(0, human = true))
    }

    @Test
    fun `four in a row wins in every direction`() {
        // Human: 0,1,2,3 on the bottom row; model stacks on column 6.
        assertEquals(C4Result.HUMAN_WIN, ConnectFourBoard.restore(true, "0616263").result)
        // Model wins vertically in column 5.
        val vertical = ConnectFourBoard.restore(false, "5051525")
        assertEquals(C4Result.MODEL_WIN, vertical.result)
        assertEquals(listOf(5 to 0, 5 to 1, 5 to 2, 5 to 3), vertical.winningCells)
        // Human rising diagonal from (0,0) to (3,3).
        val rising = ConnectFourBoard.restore(true, "01123223633")
        assertEquals(C4Result.HUMAN_WIN, rising.result)
        assertEquals(listOf(0 to 0, 1 to 1, 2 to 2, 3 to 3), rising.winningCells)
        // Human falling diagonal from (0,3) to (3,0).
        assertEquals(C4Result.HUMAN_WIN, ConnectFourBoard.restore(true, "3221611060600").result)
        assertTrue(ConnectFourBoard.restore(true, "0616263").availableColumns.isEmpty())
    }

    @Test
    fun `a full board without a line is a draw`() {
        val draw = ConnectFourBoard.restore(true, "646230021662464536151305212023541143543500")
        assertEquals(42, draw.moves.length)
        assertEquals(C4Result.DRAW, draw.result)
    }

    @Test
    fun `backup moves win first then block then avoid gifting a win`() {
        // Model (second) has three on the bottom row at 1,2,3 and can win at 0 or 4.
        val canWin = ConnectFourBoard.restore(true, "5152636")
        assertTrue(canWin.rankedModelMoves().first() in setOf(0, 4))
        // Human threatens 0,1,2 -> model must block 3.
        val mustBlock = ConnectFourBoard.restore(true, "05162")
        assertEquals(3, mustBlock.rankedModelMoves().first())
        // Human has three on the second row; filling column 0 or 4 underneath would gift the win.
        val trap = ConnectFourBoard.restore(true, "2113362")
        assertFalse(trap.rankedModelMoves().first() in setOf(0, 4))
    }

    @Test
    fun `prompt shows the board top row first and parses replies`() {
        val board = ConnectFourBoard.restore(true, "3")
        val prompt = ConnectFourPrompt.move(board)
        assertTrue(prompt.contains("1 . . . X . . ."))
        assertTrue(prompt.indexOf("6 .") < prompt.indexOf("1 ."))
        assertEquals(4, ConnectFourPrompt.parse("5", board))
        assertEquals(0, ConnectFourPrompt.parse("Column 1", board))
        assertEquals(6, ConnectFourPrompt.parse("**Move: 7**", board))
        assertNull(ConnectFourPrompt.parse("8", board))
        assertNull(ConnectFourPrompt.parse("I like 2 or 3", board))
    }

    @Test
    fun `retry offers lettered options in ranked order`() {
        val options = listOf(3, 2, 4)
        val retry = ConnectFourPrompt.retry(options)
        assertTrue(retry.contains("A: column 4"))
        assertEquals(2, ConnectFourPrompt.parseOption("B", options))
        assertNull(ConnectFourPrompt.parseOption("D", options))
    }

    @Test
    fun `choosing a move falls back to a lettered retry`() = runTest {
        val replies = ArrayDeque(listOf("hmm", "A"))
        val opponent = object : XoOpponent {
            override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) = Unit
            override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean) = replies.removeFirst()
        }
        val board = ConnectFourBoard.restore(true, "05162")
        assertEquals(3, ChooseConnectFourMove(opponent)(GameModelFile("m", "f"), board))
    }
}
