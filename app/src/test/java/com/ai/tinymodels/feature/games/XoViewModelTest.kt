package com.ai.tinymodels.feature.games

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.domain.games.ChooseXoMove
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoGame
import com.ai.tinymodels.domain.games.XoGameRepository
import com.ai.tinymodels.domain.games.XoMark
import com.ai.tinymodels.domain.games.XoModelMissing
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.repository.ModelRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class XoViewModelTest {
    private val model = GameModelFile("local/xo", "variant.gguf")
    private val repository = FakeRepository()
    private val opponent = FakeOpponent()
    private val models = mockk<ModelRepository> {
        every { observeDownloadedFiles() } returns flowOf(emptyList())
    }

    @Test
    fun `human move is saved before inference and duplicate taps cannot start another turn`() = runTest {
        withMatch { viewModel ->
            viewModel.start(XoSide.O, model)
            runCurrent()
            assertTrue(viewModel.state.value.modelReady)
            assertTrue(opponent.prompts.isEmpty())
            viewModel.humanMove(4)
            viewModel.humanMove(8)
            runCurrent()
            assertEquals("4", repository.history.value.single().board.moves)
            assertEquals(XoWork.MODEL_TURN, viewModel.state.value.work)
            assertEquals(1, opponent.prompts.size)
            opponent.reply.complete("MOVE 1")
            runCurrent()
            assertEquals("40", viewModel.state.value.game?.board?.moves)
            assertEquals("40", repository.history.value.single().board.moves)
        }
    }

    @Test
    fun `a pending model turn resumes from storage and analysis never writes a move`() = runTest {
        repository.create(savedGame("4"))
        withMatch("existing") { viewModel ->
            runCurrent()
            assertEquals(XoWork.MODEL_TURN, viewModel.state.value.work)
            assertEquals(listOf(model), opponent.loads)
            opponent.reply.complete("MOVE 1")
            runCurrent()
            opponent.reply = CompletableDeferred("The corner is open.")
            viewModel.analyze()
            runCurrent()
            assertEquals("Advice is never free", null, viewModel.state.value.analysis)
            viewModel.showBestMove()
            viewModel.analyze()
            runCurrent()
            assertEquals("The corner is open.", viewModel.state.value.analysis)
            assertEquals("40", repository.history.value.single().board.moves)
            assertEquals(1, repository.saves)
        }
    }

    @Test
    fun `stopping inference leaves the human move saved and allows a retry`() = runTest {
        repository.create(savedGame("4"))
        withMatch("existing") { viewModel ->
            runCurrent()
            viewModel.stopThinking()
            runCurrent()
            assertNull(viewModel.state.value.work)
            assertEquals("4", repository.history.value.single().board.moves)
            opponent.reply = CompletableDeferred("Move: B")
            viewModel.askAgain()
            runCurrent()
            // Hard shows the three corners best first; B is the second corner, cell 3.
            assertEquals("42", repository.history.value.single().board.moves)
        }
    }

    @Test
    fun `completed games can be opened without the original model`() = runTest {
        repository.create(savedGame("03142"))
        withMatch("existing") { viewModel ->
            runCurrent()
            assertEquals("03142", viewModel.state.value.game?.board?.moves)
            assertTrue(opponent.loads.isEmpty())
            assertNull(viewModel.state.value.error)
        }
    }

    @Test
    fun `a deleted model during analysis offers recovery without losing the board`() = runTest {
        repository.create(savedGame("40"))
        withMatch("existing") { viewModel ->
            runCurrent()
            assertTrue(viewModel.state.value.modelReady)
            opponent.missing = true
            viewModel.showBestMove()
            viewModel.analyze()
            runCurrent()
            assertEquals(XoError.MISSING_MODEL, viewModel.state.value.error)
            assertFalse(viewModel.state.value.modelReady)
            assertEquals("40", repository.history.value.single().board.moves)
        }
    }

    @Test
    fun `an unreadable reply plays the engine's block instead of failing`() = runTest {
        repository.create(savedGame("041"))
        opponent.reply.complete("MOVE 5")
        withMatch("existing") { viewModel ->
            runCurrent()
            assertNull(viewModel.state.value.error)
            assertEquals("0412", repository.history.value.single().board.moves)
            assertNull(viewModel.state.value.modelSays)
        }
    }

    @Test
    fun `the chosen level is saved and the model's reason is shown until the human moves`() = runTest {
        withMatch { viewModel ->
            viewModel.start(XoSide.O, model, GameLevel.MASTER)
            runCurrent()
            assertEquals(GameLevel.MASTER, repository.history.value.single().level)
            viewModel.humanMove(0)
            runCurrent()
            assertTrue("A game engine checked" in opponent.prompts.single())
            opponent.reply.complete("Move: A\nWhy: The centre is mine now.")
            runCurrent()
            assertEquals("04", repository.history.value.single().board.moves)
            assertEquals("The centre is mine now.", viewModel.state.value.modelSays)
            opponent.reply = CompletableDeferred()
            viewModel.humanMove(8)
            runCurrent()
            assertNull(viewModel.state.value.modelSays)
        }
    }

    @Test
    fun `analysis explains the engine's best move for the human`() = runTest {
        repository.create(savedGame("04"))
        withMatch("existing") { viewModel ->
            runCurrent()
            opponent.reply = CompletableDeferred("Take the centre.")
            viewModel.showBestMove()
            viewModel.analyze()
            runCurrent()
            assertTrue(opponent.prompts.last(), "best move for the human is cell 3" in opponent.prompts.last())
            assertEquals("Take the centre.", viewModel.state.value.analysis)
            assertEquals("04", repository.history.value.single().board.moves)
        }
    }

    @Test
    fun `the earned best move is shown until the human moves`() = runTest {
        repository.create(savedGame("04"))
        withMatch("existing") { viewModel ->
            runCurrent()
            assertNull(viewModel.state.value.bestMove)
            viewModel.showBestMove()
            runCurrent()
            assertEquals(2, viewModel.state.value.bestMove)
            assertEquals("04", repository.history.value.single().board.moves)
            viewModel.humanMove(2)
            assertNull(viewModel.state.value.bestMove)
        }
    }

    private fun TestScope.withMatch(id: String = "new", action: (XoViewModel) -> Unit) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = XoViewModel(
            SavedStateHandle(mapOf("gameId" to id)), repository, models, opponent, ChooseXoMove(opponent)
        )
        try {
            action(viewModel)
        } finally {
            viewModel.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    private fun savedGame(moves: String): XoGame =
        XoGame("existing", model, XoBoard.restore(XoMark.O, moves), 1, 1)

    private class FakeRepository : XoGameRepository {
        val history = MutableStateFlow<List<XoGame>>(emptyList())
        var saves = 0
            private set

        override fun observeHistory() = history
        override suspend fun find(id: String) = history.value.firstOrNull { it.id == id }
        override suspend fun create(game: XoGame) {
            history.value = history.value + game
        }

        override suspend fun saveMove(before: XoGame, after: XoBoard, updatedAt: Long): Boolean {
            if (find(before.id) != before) return false
            saves++
            history.value = history.value.map {
                if (it.id == before.id) it.copy(board = after, updatedAt = updatedAt) else it
            }
            return true
        }

        override suspend fun delete(id: String) {
            history.value = history.value.filterNot { it.id == id }
        }
    }

    private class FakeOpponent : XoOpponent {
        val loads = mutableListOf<GameModelFile>()
        val prompts = mutableListOf<String>()
        var missing = false
        var reply = CompletableDeferred<String>()

        override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) {
            loads += model
            onProgress(1f)
        }

        override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String {
            if (missing) throw XoModelMissing()
            prompts += prompt
            return reply.await()
        }
    }
}
