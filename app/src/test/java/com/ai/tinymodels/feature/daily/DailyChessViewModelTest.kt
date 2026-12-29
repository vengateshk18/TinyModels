package com.ai.tinymodels.feature.daily

import com.ai.tinymodels.domain.daily.ChallengeProgress
import com.ai.tinymodels.domain.daily.ChessPuzzle
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.daily.DailyChessSource
import com.ai.tinymodels.domain.daily.DailyClock
import com.ai.tinymodels.domain.daily.DailyPuzzle
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.chess.Squares
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DailyChessViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 12, 29)
    private val chess = object : DailyChessSource {
        val saved = MutableStateFlow(ChallengeProgress())
        override val chessProgress = saved
        override suspend fun chessPuzzle(date: LocalDate) = ChessPuzzle("7k/8/8/8/8/8/R7/1R4K1 w - - 0 1", 2)
        override suspend fun updateChess(change: (ChallengeProgress) -> ChallengeProgress) { saved.value = change(saved.value) }
    }
    private val shared = object : DailyChallengeSource {
        val saved = MutableStateFlow(ChallengeProgress().solved(today.minusDays(1)))
        override val progress = saved
        override suspend fun puzzle(date: LocalDate) = DailyPuzzle("22630221645650", 2)
        override suspend fun update(change: (ChallengeProgress) -> ChallengeProgress) { saved.value = change(saved.value) }
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = DailyChessViewModel(chess, shared, object : GameRecordSource {
        override fun observeRecords() = flowOf(emptyList<GameRecord>())
    }, DailyClock({ today }, ZoneOffset.UTC), dispatcher)

    private fun DailyChessViewModel.move(uci: String) = move(Squares.parse(uci.take(2))!!, Squares.parse(uci.drop(2))!!)

    @Test fun `solving it counts the day and keeps the games streak`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(1, vm.state.value.streak)
        vm.move("a2a7")
        advanceUntilIdle()
        assertEquals(ChallengeMessage.GOOD_MOVE, vm.state.value.message)
        assertFalse(vm.state.value.solved)
        vm.move("b1b8")
        advanceUntilIdle()
        assertTrue(vm.state.value.solved)
        assertTrue(chess.saved.value.solvedOn(today))
        assertEquals(2, vm.state.value.streak)
        assertFalse("the Connect Four puzzle is still open", shared.saved.value.solvedOn(today))
        assertEquals("the shared streak is saved", shared.saved.value, ChallengeProgress.decode(shared.saved.value.encode()))
    }

    @Test fun `a wrong move is shown, counted and taken back`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.move("a2a3")
        runCurrent()
        assertEquals(1, vm.state.value.game!!.moves.size)
        assertFalse(vm.state.value.canPlay)
        advanceUntilIdle()
        assertEquals(0, vm.state.value.game!!.moves.size)
        assertEquals(1, chess.saved.value.on(today).misses)
        assertTrue(vm.state.value.canPlay)
    }

    @Test fun `a hint is used up with the next move`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.hint()
        advanceUntilIdle()
        val hint = assertNotNull(vm.state.value.board.hint).let { vm.state.value.board.hint!! }
        vm.move(hint.from, hint.to)
        advanceUntilIdle()
        assertNull(vm.state.value.board.hint)
        assertEquals(1, vm.state.value.round!!.movesLeft)
    }

    @Test fun `a solved day opens on the mate`() = runTest(dispatcher) {
        chess.saved.value = ChallengeProgress().solved(today)
        val vm = viewModel()
        advanceUntilIdle()
        assertTrue(vm.state.value.round!!.solved)
        assertFalse(vm.state.value.canPlay)
    }
}
