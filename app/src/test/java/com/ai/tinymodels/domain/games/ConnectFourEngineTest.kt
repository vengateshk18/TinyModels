package com.ai.tinymodels.domain.games

import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectFourEngineTest {
    private val master = ConnectFourEngine.forLevel(GameLevel.MASTER)

    @Test
    fun `the engine wins at once when it can`() {
        // Model (second) has 1,2,3 on the bottom row.
        val best = master.rate(ConnectFourBoard.restore(true, "5152636")).first()
        assertTrue(best.move in setOf(0, 4))
        assertEquals(MoveNote.WINS_NOW, best.note)
    }

    @Test
    fun `the engine blocks a human three`() {
        val best = master.rate(ConnectFourBoard.restore(true, "05162")).first()
        assertEquals(3, best.move)
        assertEquals(MoveNote.BLOCKS_WIN, best.note)
    }

    @Test
    fun `filling under a human three is rated as losing`() {
        // Human has three on the second row; playing column 0 or 4 lets the human win on top.
        val rated = master.rate(ConnectFourBoard.restore(true, "2113362")).associateBy { it.move }
        assertEquals(MoveNote.LOSING, rated.getValue(0).note)
        assertEquals(MoveNote.LOSING, rated.getValue(4).note)
        assertFalse(master.rate(ConnectFourBoard.restore(true, "2113362")).first().move in setOf(0, 4))
    }

    @Test
    fun `the engine sees an open three as a forced win`() {
        // Model (first) owns 2 and 3 on the bottom; the human stacked on column 6.
        // Playing 1 or 4 makes an open three that cannot be stopped.
        val best = master.rate(ConnectFourBoard.restore(false, "2636")).first()
        assertTrue(best.move in setOf(1, 4))
        assertEquals(MoveNote.WINNING, best.note)
    }

    @Test
    fun `master beats the old one-ply backup from many openings`() {
        val random = Random(7)
        var losses = 0
        var wins = 0
        repeat(12) { game ->
            var board = ConnectFourBoard.start(humanFirst = game % 2 == 0)
            // Two random opening discs each way for variety.
            repeat(2) {
                val column = board.availableColumns.random(random)
                board = board.play(column, board.humanTurn)!!
            }
            while (board.result == C4Result.IN_PROGRESS) {
                board = if (board.humanTurn) {
                    // The "human" is the old heuristic, playing from its own seat.
                    board.play(mirrorHeuristic(board), human = true)!!
                } else {
                    board.play(master.rate(board).first().move, human = false)!!
                }
            }
            if (board.result == C4Result.HUMAN_WIN) losses++
            if (board.result == C4Result.MODEL_WIN) wins++
        }
        assertEquals(0, losses)
        assertTrue("master only won $wins of 12", wins >= 10)
    }

    @Test
    fun `master never loses to random play`() {
        val random = Random(11)
        repeat(10) { game ->
            var board = ConnectFourBoard.start(humanFirst = game % 2 == 0)
            while (board.result == C4Result.IN_PROGRESS) {
                board = if (board.humanTurn) board.play(board.availableColumns.random(random), true)!!
                else board.play(master.rate(board).first().move, false)!!
            }
            assertEquals(C4Result.MODEL_WIN, board.result)
        }
    }

    @Test
    fun `easy search is shallower than master`() {
        assertTrue(ConnectFourEngine.forLevel(GameLevel.EASY).depth < master.depth)
        assertTrue(ConnectFourEngine.forLevel(GameLevel.MEDIUM).depth < ConnectFourEngine.forLevel(GameLevel.HARD).depth)
    }

    @Test
    fun `a finished board has no moves to rate`() {
        assertTrue(master.rate(ConnectFourBoard.restore(true, "0616263")).isEmpty())
    }

    @Test
    fun `the model picks an engine option and keeps its reason`() = runBlocking {
        val prompts = mutableListOf<String>()
        val opponent = object : XoOpponent {
            override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) = Unit
            override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String {
                prompts += prompt
                return "Move: A\nWhy: You had three in a row."
            }
        }
        val board = ConnectFourBoard.restore(true, "05162")
        val move = ChooseConnectFourMove(opponent, Random(1))(GameModelFile("m", "f"), board, GameLevel.HARD)!!
        assertEquals(3, move.move)
        assertEquals("You had three in a row.", move.why)
        assertEquals(1, prompts.size)
        assertTrue("A: column 4" in prompts.single())
    }

    /** The pre-engine backup heuristic, applied for the human seat by swapping sides. */
    private fun mirrorHeuristic(board: ConnectFourBoard): Int {
        val swapped = ConnectFourBoard.restore(!board.humanFirst, board.moves)
        return swapped.rankedModelMoves().first()
    }
}
