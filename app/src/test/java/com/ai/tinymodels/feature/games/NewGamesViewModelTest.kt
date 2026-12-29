package com.ai.tinymodels.feature.games

import androidx.lifecycle.SavedStateHandle
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverPage
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.domain.games.ChooseConnectFourMove
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameServerBusy
import com.ai.tinymodels.domain.games.GameTurnProgress
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.NoGameModel
import com.ai.tinymodels.domain.games.QuizKind
import com.ai.tinymodels.domain.games.RiddleBank
import com.ai.tinymodels.domain.games.RiddleGame
import com.ai.tinymodels.domain.games.RiddleRoundState
import com.ai.tinymodels.domain.games.TwentyAnswer
import com.ai.tinymodels.domain.games.TwentyQuestions
import com.ai.tinymodels.domain.games.TwentySecrets
import com.ai.tinymodels.domain.games.WordGame
import com.ai.tinymodels.domain.games.WordHint
import com.ai.tinymodels.domain.games.PaperQuizGame
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.coVerify
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NewGamesViewModelTest {
    private val store = FakeGameStore()
    private val saved = SavedStateHandle(mapOf("gameId" to "new"))

    @Test
    fun `connect four saves the human disc before the model answers`() = runTest {
        val opponent = ScriptedOpponent("Move: A\nWhy: I stack the centre.")
        withViewModel({ ConnectFourViewModel(saved, store, noModels(), opponent, ChooseConnectFourMove(opponent, Random(1), testDispatchers)) }) { vm ->
            vm.start(testModel, humanFirst = true, level = GameLevel.MASTER)
            runCurrent()
            assertTrue(vm.state.value.modelReady)
            assertEquals("first:master", store.current.side)
            vm.drop(3)
            runCurrent()
            assertEquals(2, store.current.position.length)
            assertTrue(vm.state.value.game!!.humanTurn)
            assertEquals("I stack the centre.", vm.state.value.modelSays)
        }
    }

    @Test
    fun `connect four plays the engine's column when the reply is unreadable`() = runTest {
        val opponent = ScriptedOpponent("maybe")
        withViewModel({ ConnectFourViewModel(saved, store, noModels(), opponent, ChooseConnectFourMove(opponent, Random(1), testDispatchers)) }) { vm ->
            vm.start(testModel, humanFirst = false)
            runCurrent()
            assertNull(vm.state.value.error)
            assertEquals("3", store.current.position)
            assertEquals("second:hard", store.current.side)
            assertNull(vm.state.value.modelSays)
        }
    }

    @Test
    fun `connect four shows the earned best move until the player moves`() = runTest {
        val opponent = ScriptedOpponent("maybe")
        withViewModel({ ConnectFourViewModel(saved, store, noModels(), opponent, ChooseConnectFourMove(opponent, Random(1), testDispatchers)) }) { vm ->
            vm.start(testModel, humanFirst = false)
            runCurrent()
            val before = store.current.position
            vm.showBestMove()
            assertTrue("The board waits for the reward", vm.state.value.busy)
            vm.stopThinking()
            runCurrent()
            val best = requireNotNull(vm.state.value.bestMove)
            assertTrue(best in vm.state.value.game!!.availableColumns)
            assertEquals(before, store.current.position)
            vm.drop(best)
            assertNull(vm.state.value.bestMove)
        }
    }

    @Test
    fun `an earned word hint is saved first and stays available if the model fails`() = runTest {
        var full = false
        val scripted = ScriptedOpponent()
        val opponent = object : XoOpponent by scripted {
            override suspend fun generate(model: GameModelFile, prompt: String, maxChars: Int): String =
                if (full) throw GameServerBusy() else ""
        }
        withViewModel({ WordsViewModel(saved, store, noModels(), opponent, Random(1)) }) { vm ->
            vm.start(testModel)
            runCurrent()
            vm.hint(); runCurrent()
            assertTrue("No hint is free", vm.state.value.game!!.hints.isEmpty())
            vm.rewardHint(); runCurrent()
            assertEquals("The first one is earned too", 1, vm.state.value.game!!.hints.size)
            assertEquals(0, vm.state.value.game!!.hintsLeft)
            full = true
            vm.rewardHint()
            runCurrent()
            assertEquals(1, vm.state.value.game!!.hintsLeft)
            full = false
            vm.hint()
            runCurrent()
            assertEquals(2, vm.state.value.game!!.hints.size)
            vm.rewardHint()
            runCurrent()
            assertEquals(3, vm.state.value.game!!.hints.size)
        }
    }

    @Test
    fun `a full server queue never consumes a word hint or fabricates a fallback`() = runTest {
        val opponent = object : XoOpponent by ScriptedOpponent() {
            override suspend fun generate(model: GameModelFile, prompt: String, maxChars: Int): String =
                throw GameServerBusy()
        }
        withViewModel({ WordsViewModel(saved, store, noModels(), opponent, Random(1)) }) { vm ->
            vm.start(testModel)
            runCurrent()
            vm.rewardHint()
            runCurrent()
            assertEquals(GameError.SERVER_BUSY, vm.state.value.error)
            assertFalse(vm.state.value.canUseBackup)
            assertTrue(vm.state.value.game!!.hints.isEmpty())
            assertEquals("Earned and still there", 1, vm.state.value.game!!.hintsLeft)
        }
    }

    @Test
    fun `cancelling a queued game turn restores controls and does not save an answer`() = runTest {
        val opponent = object : XoOpponent by ScriptedOpponent() {
            override suspend fun generate(model: GameModelFile, prompt: String, maxChars: Int): String {
                val ticket = requireNotNull(currentCoroutineContext()[GameTurnProgress])
                ticket.onQueued(true)
                try {
                    awaitCancellation()
                } finally {
                    ticket.onQueued(false)
                }
            }
        }
        withViewModel({ TwentyQuestionsViewModel(saved, store, noModels(), opponent, Random(5)) }) { vm ->
            vm.start(testModel)
            runCurrent()
            val before = store.current.position
            vm.ask("Is it alive?")
            runCurrent()
            assertTrue(vm.state.value.queued)
            vm.stopThinking()
            runCurrent()
            assertFalse(vm.state.value.queued)
            assertFalse(vm.state.value.busy)
            assertEquals(before, store.current.position)
            assertNull(vm.state.value.error)
        }
    }

    @Test
    fun `word guesses are scored locally and model clues never leak the word`() = runTest {
        val opponent = ScriptedOpponent()
        withViewModel({ WordsViewModel(saved, store, noModels(), opponent, Random(1)) }) { vm ->
            vm.start(testModel)
            runCurrent()
            val secret = vm.state.value.game!!.secret
            opponent.replies += "The word is $secret"
            assertFalse(vm.guess("ab"))
            assertTrue(vm.guess(if (secret == "stone") "crane" else "stone"))
            runCurrent()
            vm.rewardHint()
            runCurrent()
            val game = WordGame.decode(store.current.position)
            assertEquals(1, game.guesses.size)
            assertTrue(game.hints.single() is WordHint.Letter)
            opponent.replies += "A useful clue."
            vm.rewardHint()
            runCurrent()
            assertEquals(WordHint.Clue("A useful clue."), vm.state.value.game!!.hints.last())
        }
    }

    @Test
    fun `riddles fall back to a written riddle and accept the right answer`() = runTest {
        val opponent = ScriptedOpponent()
        withViewModel({ RiddlesViewModel(saved, store, noModels(), opponent, Random(3)) }) { vm ->
            val first = RiddleBank.riddles[0]
            vm.start(testModel)
            runCurrent()
            val riddle = RiddleBank.riddles[vm.state.value.game!!.round.riddle]
            assertEquals(riddle.fallback, vm.state.value.game!!.round.text)
            vm.guess("definitely not it")
            runCurrent()
            assertEquals(1, vm.state.value.game!!.round.guesses.size)
            vm.guess(riddle.answer)
            runCurrent()
            assertEquals(RiddleRoundState.SOLVED, RiddleGame.decode(store.current.position).round.state)
            opponent.replies += "A brand new riddle about something."
            vm.next()
            runCurrent()
            assertEquals(1, vm.state.value.game!!.index)
            assertTrue(vm.state.value.game!!.round.text.isNotBlank())
            assertTrue(first.answer.isNotBlank())
        }
    }

    @Test
    fun `twenty questions wins on naming and keeps a question when the model is unclear`() = runTest {
        val opponent = ScriptedOpponent("I am not sure", "No.")
        withViewModel({ TwentyQuestionsViewModel(saved, store, noModels(), opponent, Random(5)) }) { vm ->
            vm.start(testModel)
            runCurrent()
            vm.ask("Is it alive?")
            runCurrent()
            assertEquals(GameError.MODEL_REPLY, vm.state.value.error)
            assertEquals(20, vm.state.value.game!!.questionsLeft)
            vm.ask("Is it alive?")
            runCurrent()
            assertEquals(TwentyAnswer.NO, vm.state.value.game!!.turns.single().answer)
            val secret = TwentySecrets.secrets[vm.state.value.game!!.secret]
            vm.ask("Is it a ${secret.name}?")
            runCurrent()
            assertEquals(GameOutcome.WIN, TwentyQuestions.decode(store.current.position).outcome)
            assertEquals(2, opponent.prompts.size)
        }
    }

    @Test
    fun `paper quiz needs four saved papers and can play without a model`() = runTest {
        val papers = (1..5).map { DiscoverEntry("2601.0000$it", "Paper $it", "2026-12-10", summary = "Summary $it.", upvotes = it) }
        val source = mockk<DiscoverSource>(relaxed = true)
        coEvery { source.cached(DiscoverFeed.PAPERS) } returns DiscoverPage(papers.take(3), updatedAt = Long.MAX_VALUE / 2)
        val network = mockk<NetworkMonitor> { every { isOnline } returns MutableStateFlow(false) }
        val opponent = mockk<XoOpponent>() // No native load, retention, or inference is valid in this mode.
        withViewModel({ PaperQuizViewModel(saved, store, noModels(), opponent, source, network, Random(2)) }) { vm ->
            vm.start(null)
            assertEquals(GameWork.PREPARING, vm.state.value.work)
            runCurrent()
            assertEquals(GameError.NO_PAPERS, vm.state.value.error)
            assertNull(vm.state.value.game)
            coEvery { source.cached(DiscoverFeed.PAPERS) } returns DiscoverPage(papers, updatedAt = Long.MAX_VALUE / 2)
            vm.start(null)
            runCurrent()
            assertEquals(NoGameModel, store.current.model)
            coVerify { opponent wasNot Called }
            assertFalse(vm.state.value.queued)
            val question = vm.state.value.game!!.question
            vm.answer(question.answer)
            runCurrent()
            assertEquals(1, PaperQuizGame.decode(store.current.position).score)
        }
    }

    @Test
    fun `paper quiz uses a parsed model question and keeps local ones when parsing fails`() = runTest {
        val papers = (1..5).map { DiscoverEntry("2601.0000$it", "Paper $it", "2026-12-10", summary = "Summary $it.", upvotes = it) }
        val source = mockk<DiscoverSource>(relaxed = true)
        coEvery { source.cached(DiscoverFeed.PAPERS) } returns DiscoverPage(papers, updatedAt = Long.MAX_VALUE / 2)
        val network = mockk<NetworkMonitor> { every { isOnline } returns MutableStateFlow(false) }
        val opponent = ScriptedOpponent(
            "Question: What do these papers study?\nA) Cats\nB) Models\nC) Roads\nD) Songs\nAnswer: B",
            "unparseable"
        )
        withViewModel({ PaperQuizViewModel(saved, store, noModels(), opponent, source, network, Random(2)) }) { vm ->
            vm.start(testModel)
            runCurrent()
            val kinds = vm.state.value.game!!.questions.map { it.kind }
            assertEquals(1, kinds.count { it == QuizKind.MODEL })
            assertEquals(5, kinds.size)
        }
    }

    @Test
    fun `the word of the day starts without a model and continues when opened again`() = runTest {
        val id = com.ai.tinymodels.domain.games.DailyWord.id(java.time.LocalDate.of(2026, 12, 24))
        val daily = SavedStateHandle(mapOf("gameId" to id))
        withViewModel({ WordsViewModel(daily, store, noModels(), ScriptedOpponent(), Random(1)) }) { vm ->
            runCurrent()
            assertEquals(id, store.current.id)
            assertEquals(com.ai.tinymodels.domain.games.NoGameModel, store.current.model)
            assertTrue(vm.guess("crane"))
            runCurrent()
            vm.rewardHint()
            runCurrent()
            assertTrue(vm.state.value.game!!.hints.single() is com.ai.tinymodels.domain.games.WordHint.Letter)
        }
        withViewModel({ WordsViewModel(SavedStateHandle(mapOf("gameId" to id)), store, noModels(), ScriptedOpponent(), Random(1)) }) { vm ->
            runCurrent()
            assertEquals(listOf("crane"), vm.state.value.game!!.guesses)
            assertEquals(1, store.games.value.size)
        }
    }

    @Test
    fun `an earned riddle clue arrives even when the model is busy`() = runTest {
        var full = false
        val opponent = object : XoOpponent by ScriptedOpponent() {
            override suspend fun generate(model: GameModelFile, prompt: String, maxChars: Int): String = if (full) throw GameServerBusy() else ""
        }
        withViewModel({ RiddlesViewModel(saved, store, noModels(), opponent, Random(3)) }) { vm ->
            vm.start(testModel); runCurrent()
            full = true
            vm.hint(); vm.stopThinking(); runCurrent()
            assertTrue(vm.state.value.game!!.round.hint!!.isNotBlank())
            assertNull(vm.state.value.error)
        }
    }

    @Test
    fun `twenty questions gives a letter for each earned hint and saves it`() = runTest {
        withViewModel({ TwentyQuestionsViewModel(saved, store, noModels(), ScriptedOpponent(), Random(5)) }) { vm ->
            vm.start(testModel); runCurrent()
            vm.hint(); runCurrent()
            assertEquals(1, com.ai.tinymodels.domain.games.TwentyQuestions.decode(store.current.position).hints)
        }
    }

    @Test
    fun `connect four advice comes only with an earned hint`() = runTest {
        val opponent = ScriptedOpponent("Take the middle.")
        withViewModel({ ConnectFourViewModel(saved, store, noModels(), opponent, com.ai.tinymodels.domain.games.ChooseConnectFourMove(opponent, Random(1), testDispatchers)) }) { vm ->
            vm.start(testModel, humanFirst = true); runCurrent()
            vm.analyze(); runCurrent()
            assertNull(vm.state.value.note)
            vm.showBestMove(); runCurrent()
            vm.analyze(); runCurrent()
            assertEquals("Take the middle.", vm.state.value.note)
        }
    }
}
