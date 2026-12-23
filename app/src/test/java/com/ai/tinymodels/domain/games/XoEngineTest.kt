package com.ai.tinymodels.domain.games

import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XoEngineTest {
    @Test
    fun `the engine takes a win before anything else`() {
        // Human X at 0 and 1 and 7; model O at 3 and 4 can win at 5.
        val board = XoBoard.restore(XoMark.X, "03147")
        val best = XoEngine.rate(board).first()
        assertEquals(5, best.move)
        assertEquals(MoveNote.WINS_NOW, best.note)
    }

    @Test
    fun `the engine blocks a human line and marks the other moves as losing`() {
        // Human X at 0 and 1 threatens 2; model O has the center.
        val rated = XoEngine.rate(XoBoard.restore(XoMark.X, "041"))
        assertEquals(2, rated.first().move)
        assertEquals(MoveNote.BLOCKS_WIN, rated.first().note)
        assertTrue(rated.drop(1).all { it.note == MoveNote.LOSING })
    }

    @Test
    fun `an edge reply to a corner opening is rated as losing`() {
        // Human X takes corner 0; an edge reply (1) loses with perfect play, the center holds.
        val rated = XoEngine.rate(XoBoard.restore(XoMark.X, "0")).associateBy { it.move }
        assertEquals(MoveNote.EVEN, rated.getValue(4).note)
        assertEquals(MoveNote.LOSING, rated.getValue(1).note)
    }

    @Test
    fun `a master model never loses whatever option letter it picks`() = runBlocking {
        // Every human strategy against every possible model letter choice, from both sides.
        for (humanMark in XoMark.entries) {
            val losses = losingLines(XoBoard.start(humanMark))
            assertEquals("master lost as ${humanMark.other}: $losses", emptyList<String>(), losses)
        }
    }

    @Test
    fun `easy offers every legal cell without engine notes`() {
        val board = XoBoard.restore(XoMark.X, "4")
        val options = MovePolicy.options(GameLevel.EASY, XoEngine.rate(board), Random(1))
        assertEquals(board.availableMoves.toSet(), options.map { it.move }.toSet())
        val prompt = XoPrompt.guided(board, GameLevel.EASY, options)
        assertTrue("wins" !in prompt && "loses" !in prompt)
        assertTrue("Move: <letter>" in prompt)
    }

    @Test
    fun `hard replaces a losing pick with the engine's best move`() {
        val rated = XoEngine.rate(XoBoard.restore(XoMark.X, "041"))
        val losing = rated.last()
        assertEquals(MoveNote.LOSING, losing.note)
        val settled = MovePolicy.settle(GameLevel.HARD, rated, losing)
        assertEquals(2, settled.move)
        assertEquals(losing, MovePolicy.settle(GameLevel.MEDIUM, rated, losing))
    }

    @Test
    fun `the model's letter and reason are read from the reply format`() {
        assertEquals(OptionReply(1, "It blocks your row."), MoveReply.parse("Move: B\nWhy: It blocks your row.", 3))
        assertEquals(OptionReply(0, null), MoveReply.parse("**Move:** a", 3))
        assertEquals(OptionReply(2, null), MoveReply.parse("C", 3))
        assertEquals(OptionReply(1, "center is strong"), MoveReply.parse("Option B because center is strong", 3))
        assertEquals(null, MoveReply.parse("Move: D", 3))
        assertEquals(null, MoveReply.parse("A or B", 3))
        assertEquals(null, MoveReply.parse("I am not sure", 3))
    }

    @Test
    fun `the model picks one engine option with one call and its reason is kept`() = runBlocking {
        val prompts = mutableListOf<String>()
        val opponent = scripted(prompts) { "Move: A\nWhy: Taking the block keeps me alive." }
        val game = XoGame("g", GameModelFile("m", "f.gguf"), XoBoard.restore(XoMark.X, "041"), 1, 1, GameLevel.HARD)
        val move = ChooseXoMove(opponent, Random(3))(game)!!
        assertEquals(2, move.move)
        assertEquals("Taking the block keeps me alive.", move.why)
        assertEquals(false, move.byEngine)
        assertEquals(1, prompts.size)
        assertTrue("A: cell 3" in prompts.single())
        assertTrue("blocks" in prompts.single())
    }

    @Test
    fun `an unreadable reply falls back to the engine without a second call`() = runBlocking {
        val prompts = mutableListOf<String>()
        val opponent = scripted(prompts) { "hmm, tricky" }
        val game = XoGame("g", GameModelFile("m", "f.gguf"), XoBoard.restore(XoMark.X, "041"), 1, 1, GameLevel.MASTER)
        val move = ChooseXoMove(opponent, Random(3))(game)!!
        assertEquals(2, move.move)
        assertEquals(true, move.byEngine)
        assertEquals(null, move.why)
        assertEquals(1, prompts.size)
    }

    @Test
    fun `a blunder overridden by the engine drops the model's reason`() = runBlocking {
        val board = XoBoard.restore(XoMark.X, "041")
        val opponent = scripted(mutableListOf()) { prompt ->
            // Pick whichever letter the prompt offers for a losing cell, if any.
            val losing = prompt.lines().firstOrNull { "loses" in it }?.first()
            "Move: ${losing ?: 'A'}\nWhy: I like it."
        }
        val game = XoGame("g", GameModelFile("m", "f.gguf"), board, 1, 1, GameLevel.HARD)
        val move = ChooseXoMove(opponent, Random(9))(game)!!
        assertEquals(2, move.move)
        if (move.byEngine) assertEquals(null, move.why)
    }

    @Test
    fun `stored sides keep the level and old rows default to hard`() {
        assertEquals("X:master", GameSide.encode("X", GameLevel.MASTER))
        assertEquals("X" to GameLevel.MASTER, GameSide.decode("X:master"))
        assertEquals("first" to GameLevel.DEFAULT, GameSide.decode("first"))
        assertEquals(GameLevel.HARD, GameLevel.DEFAULT)
        assertEquals(GameOutcome.WIN, GameOutcomes.of(GameKind.XO, "X:easy", "03142"))
        assertEquals(GameOutcome.WIN, GameOutcomes.of(GameKind.XO, "X", "03142"))
        assertEquals(GameOutcome.IN_PROGRESS, GameOutcomes.of(GameKind.XO, "O:hard", "0314"))
        assertEquals(GameOutcome.WIN, GameOutcomes.of(GameKind.CONNECT_FOUR, "first:hard", "0616263"))
    }

    private fun scripted(prompts: MutableList<String>, reply: (String) -> String) = object : XoOpponent {
        override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) = Unit
        override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String {
            prompts += prompt
            return reply(prompt)
        }
    }

    /** Plays every human move and every model letter; returns move strings where the model lost. */
    private suspend fun losingLines(board: XoBoard): List<String> {
        if (board.result == XoResult.MODEL_WIN || board.result == XoResult.DRAW) return emptyList()
        if (board.result == XoResult.HUMAN_WIN) return listOf(board.moves)
        if (board.humanTurn) return board.availableMoves.flatMap { losingLines(board.play(it, human = true)!!) }
        val rated = XoEngine.rate(board)
        val options = MovePolicy.options(GameLevel.MASTER, rated, Random(0))
        return options.indices.flatMap { letter ->
            val settled = MovePolicy.settle(GameLevel.MASTER, rated, options[letter])
            losingLines(board.play(settled.move, human = false)!!)
        }
    }
}
