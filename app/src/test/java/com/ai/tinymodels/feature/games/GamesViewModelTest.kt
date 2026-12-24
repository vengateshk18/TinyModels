package com.ai.tinymodels.feature.games

import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.StoredGame
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GamesViewModelTest {
    private val store = FakeGameStore()
    private val records = object : GameRecordSource {
        override fun observeRecords() = store.games.map { games ->
            games.sortedByDescending(StoredGame::updatedAt).map {
                GameRecord(it.id, it.kind, it.model, if (it.position == "won") GameOutcome.WIN else GameOutcome.LOSS,
                    it.createdAt, it.updatedAt)
            }
        }
    }

    @Test
    fun `history covers every game kind with stats and deletes by kind`() = runTest {
        val now = System.currentTimeMillis()
        store.create(StoredGame("a", GameKind.WORDS, testModel, "", "won", now - 2, now - 2))
        store.create(StoredGame("b", GameKind.CONNECT_FOUR, testModel, "first", "lost", now - 1, now - 1))
        withViewModel({ GamesViewModel(records, store, NoChallenges) }) { vm ->
            runCurrent()
            assertEquals(listOf("b", "a"), vm.state.value.history?.map(GameRecord::id))
            assertEquals(2, vm.state.value.stats.played)
            assertEquals(50, vm.state.value.stats.winRate)
            assertTrue(vm.state.value.stats.playedToday)
            vm.delete(vm.state.value.history!!.first())
            runCurrent()
            assertEquals(listOf("a"), store.games.value.map(StoredGame::id))
            assertEquals(1, vm.state.value.stats.played)
        }
    }
}
