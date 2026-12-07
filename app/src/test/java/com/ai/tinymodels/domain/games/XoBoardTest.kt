package com.ai.tinymodels.domain.games

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XoBoardTest {
    @Test
    fun `human opens as O and three marks in a row end the game`() {
        val opening = XoBoard.start(XoMark.O)
        assertEquals(XoMark.O, opening.play(0, human = true)?.cells?.first())
        assertNull(opening.play(0, human = false))
        val board = XoBoard.restore(XoMark.O, "03142")
        assertEquals(listOf(0, 1, 2), board.winningLine)
        assertEquals(XoResult.HUMAN_WIN, board.result)
        assertNull(board.play(5, human = false))
    }

    @Test
    fun `a model win and a full board draw finish the match`() {
        assertEquals(XoResult.MODEL_WIN, XoBoard.restore(XoMark.X, "031465").result)
        assertEquals(XoResult.DRAW, XoBoard.restore(XoMark.X, "012436587").result)
    }

    @Test
    fun `formatted final moves and explicit choices survive a board recap`() {
        val board = XoBoard.restore(XoMark.X, "4")
        val recap = "The current board state is:\n1 | 2 | 3\n4 | X | 6\n7 | 8 | 9\n"
        assertEquals(0, XoPrompt.parse(recap + "\n**MOVE 1**", board))
        assertEquals(2, XoPrompt.parse(recap + "\nI choose cell **3** because it is a corner.", board))
        assertEquals(8, XoPrompt.parse("```text\n9\n```", board))
        assertNull(XoPrompt.parse(recap, board))
        assertNull(XoPrompt.parse(recap + "I choose cell 5.", board))
        assertNull(XoPrompt.parse(recap + "I choose cell 1 or 3.", board))
        assertNull(XoPrompt.parse(recap + "MOVE 1\nMOVE 3", board))
    }

    @Test
    fun `model sees only legal cells and retries an occupied or ambiguous response`() = runBlocking {
        val board = XoBoard.restore(XoMark.X, "4")
        val prompts = mutableListOf<String>()
        val replies = ArrayDeque(listOf("MOVE 5", "MOVE 1"))
        val opponent = object : XoOpponent {
            override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) = Unit
            override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String {
                prompts += prompt
                return replies.removeFirst()
            }
        }
        val game = XoGame("one", GameModelFile("model", "variant.gguf"), board, 1, 1)
        assertEquals(0, ChooseXoMove(opponent)(game))
        assertTrue("Empty cells: 1, 2, 3, 4, 6, 7, 8, 9." in prompts.first())
        assertTrue("previous response was invalid" in prompts.last())
        assertNull(XoPrompt.parse("MOVE 1 or MOVE 2", board))
        assertNull(XoPrompt.parse("MOVE 10", board))
    }

    @Test
    fun `an occupied center triggers a lettered choice from ranked legal cells`() = runBlocking {
        val game = XoGame("one", GameModelFile("model", "model.litertlm"), XoBoard.restore(XoMark.X, "4"), 1, 1)
        val opponent = object : XoOpponent {
            override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) = Unit
            override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String =
                if ("B: cell 3" in prompt) "**B**" else "5"
        }
        assertEquals(2, ChooseXoMove(opponent)(game))
    }
}
