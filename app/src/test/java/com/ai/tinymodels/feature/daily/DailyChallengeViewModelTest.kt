package com.ai.tinymodels.feature.daily

import com.ai.tinymodels.domain.daily.ChallengeProgress
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.daily.DailyClock
import com.ai.tinymodels.domain.daily.DailyPuzzle
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.GameRecordSource
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
class DailyChallengeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.of(2026, 12, 24)
    private val source = FakeChallenge()
    private val records = MutableStateFlow<List<GameRecord>>(emptyList())

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = DailyChallengeViewModel(source, object : GameRecordSource {
        override fun observeRecords(): Flow<List<GameRecord>> = records
    }, DailyClock({ today }, ZoneOffset.UTC), dispatcher)

    /** Plays the winning columns until the puzzle is solved. */
    private fun DailyChallengeViewModel.solve() {
        repeat(state.value.puzzle!!.winIn) {
            drop(state.value.round!!.hint()!!)
            dispatcher.scheduler.advanceUntilIdle()
        }
    }

    @Test
    fun `today's puzzle opens ready to play`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.state.value
        assertEquals(2, state.puzzle?.winIn)
        assertTrue(state.canPlay)
        assertFalse(state.solved)
        assertEquals(0, state.progress.misses)
    }

    @Test
    fun `solving counts the day and grows the streak`() = runTest(dispatcher) {
        source.saved.value = ChallengeProgress().solved(today.minusDays(1)).solved(today.minusDays(2))
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(2, vm.state.value.streak)
        vm.solve()
        assertTrue(vm.state.value.solved)
        assertTrue(source.saved.value.solvedOn(today))
        assertEquals(3, vm.state.value.streak)
        assertFalse(vm.state.value.canPlay)
    }

    @Test
    fun `a wrong move is shown, counted and taken back`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val start = vm.state.value.round!!.board
        val wrong = start.availableColumns.first { it != vm.state.value.round!!.hint() }
        vm.drop(wrong)
        dispatcher.scheduler.runCurrent()
        assertEquals(start.moves.length + 1, vm.state.value.board!!.moves.length)
        assertEquals(ChallengeMessage.TRY_AGAIN, vm.state.value.message)
        assertFalse(vm.state.value.canPlay)
        advanceUntilIdle()
        assertEquals(start, vm.state.value.board)
        assertEquals(1, source.saved.value.on(today).misses)
        assertTrue(vm.state.value.canPlay)
    }

    @Test
    fun `the first hint is free and the next one has to be earned`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertTrue(vm.state.value.freeHint)
        vm.hint()
        advanceUntilIdle()
        val column = vm.state.value.hintColumn
        assertNotNull(column)
        assertFalse(vm.state.value.freeHint)
        vm.drop(column!!)
        advanceUntilIdle()
        assertNull(vm.state.value.hintColumn)
        vm.hint()
        advanceUntilIdle()
        assertNull(vm.state.value.hintColumn)
        vm.earnedHint()
        advanceUntilIdle()
        assertNotNull(vm.state.value.hintColumn)
        assertEquals(2, source.saved.value.on(today).hints)
    }

    @Test
    fun `an already solved day opens finished and changes nothing`() = runTest(dispatcher) {
        val before = ChallengeProgress().missed(today).solved(today)
        source.saved.value = before
        val vm = viewModel()
        advanceUntilIdle()
        assertTrue(vm.state.value.solved)
        assertTrue(vm.state.value.round!!.solved)
        assertEquals(1, vm.state.value.progress.misses)
        vm.drop(3)
        advanceUntilIdle()
        assertEquals(before, source.saved.value)
    }

    @Test
    fun `games played keep the streak and a missed day can be repaired once`() = runTest(dispatcher) {
        fun played(daysAgo: Long) = today.minusDays(daysAgo).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli().let {
            GameRecord("$daysAgo", GameKind.XO, GameModelFile("m", "m.task"), GameOutcome.WIN, it, it)
        }
        records.value = listOf(played(2), played(3), played(4))
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(0, vm.state.value.streak)
        assertEquals(today.minusDays(1), vm.state.value.repairable)
        assertEquals(3, vm.state.value.streakToSave)
        vm.repairStreak()
        advanceUntilIdle()
        assertEquals(4, vm.state.value.streak)
        assertNull(vm.state.value.repairable)
    }

    private class FakeChallenge : DailyChallengeSource {
        val saved = MutableStateFlow(ChallengeProgress())
        override val progress: Flow<ChallengeProgress> = saved
        override suspend fun puzzle(date: LocalDate) = DailyPuzzle("22630221645650", 2)
        override suspend fun update(change: (ChallengeProgress) -> ChallengeProgress) {
            saved.value = change(saved.value)
        }
    }
}
