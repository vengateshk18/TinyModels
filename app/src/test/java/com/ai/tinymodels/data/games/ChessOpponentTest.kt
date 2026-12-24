package com.ai.tinymodels.data.games

import com.ai.tinymodels.core.inference.scoring.TokenScorer
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoModelMissing
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.games.chess.ChessModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChessOpponentTest {
    private val events = mutableListOf<String>()
    private var downloaded = true

    private inner class Scorer : TokenScorer {
        override suspend fun read(rows: List<IntArray>, wanted: IntArray) = rows.map { FloatArray(wanted.size) }
        override suspend fun close() { events += "closed" }
    }

    private val texts = object : XoOpponent {
        override suspend fun retainModelFor(lifetime: Job) { events += "text retained" }
        override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) { events += "text ${model.fileName}" }
        override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean) = "Move: A"
    }

    private fun TestScope.opponent() = ChessOpponent(
        texts, installed = { downloaded }, freeTextModel = { events += "text model freed" }, scope = backgroundScope,
        open = { events += "opened"; Scorer() }
    )

    @Test
    fun `the chess model takes the place of the text model and is freed when the game is left`() = runTest {
        val opponent = opponent()
        val game = Job()
        opponent.retainModelFor(game)
        opponent.load(ChessModel.FILE) {}
        assertEquals(listOf("text model freed", "opened"), events)
        assertTrue(opponent.isLoaded)
        opponent.read(listOf(intArrayOf(1)), intArrayOf(2))
        game.cancel()
        runCurrent()
        assertEquals("closed", events.last())
        assertFalse("Nothing may stay in memory without a game", opponent.isLoaded)
    }

    @Test
    fun `it is freed even when the game is left while it loads`() = runTest {
        val opponent = opponent()
        val game = Job()
        opponent.retainModelFor(game)
        game.cancel()
        opponent.load(ChessModel.FILE) {}
        runCurrent()
        assertFalse(opponent.isLoaded)
    }

    @Test
    fun `a second game keeps it until both are gone`() = runTest {
        val opponent = opponent()
        val first = Job(); val second = Job()
        opponent.retainModelFor(first); opponent.load(ChessModel.FILE) {}
        opponent.retainModelFor(second); opponent.load(ChessModel.FILE) {}
        assertEquals(1, events.count { it == "opened" })
        first.cancel(); runCurrent()
        assertTrue(opponent.isLoaded)
        second.cancel(); runCurrent()
        assertFalse(opponent.isLoaded)
    }

    @Test
    fun `other models are played as in every other game`() = runTest {
        val opponent = opponent()
        val game = Job()
        opponent.retainModelFor(game)
        opponent.load(GameModelFile("a/b", "b.gguf")) {}
        assertEquals(listOf("text retained", "text b.gguf"), events)
        assertEquals("Move: A", opponent.respond(GameModelFile("a/b", "b.gguf"), "?", false))
        game.cancel()
    }

    @Test
    fun `without the download it says that the model is missing`() = runTest {
        downloaded = false
        try {
            opponent().load(ChessModel.FILE) {}
            fail("loaded without a file")
        } catch (_: XoModelMissing) {
        }
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `the download is one exact version`() {
        val file = AddOn.CHESS.files.single()
        assertEquals(ChessModel.FILE_NAME, file.name)
        assertEquals(154_240_256L, file.bytes)
        assertEquals("612507910b8160bced1cac27a8b177f06beba41327692c08e7e840acbe52b213", file.sha256)
        assertTrue("A moving link could change the model", "/resolve/04c020ebef1109bb7d65aed77bf1d7b6e626cc4b/" in file.url)
    }
}
