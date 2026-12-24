package com.ai.tinymodels.feature.games

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameSessionStore
import com.ai.tinymodels.domain.games.StoredGame
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.repository.ModelRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain

internal val testModel = GameModelFile("local/game", "game.task")

internal fun noModels(): ModelRepository = mockk {
    every { observeDownloadedFiles() } returns flowOf(emptyList())
}

internal class FakeGameStore : GameSessionStore {
    val games = MutableStateFlow<List<StoredGame>>(emptyList())
    val current: StoredGame get() = games.value.single()

    override fun observe(kind: GameKind) = games.map { list -> list.filter { it.kind == kind } }
    override suspend fun find(kind: GameKind, id: String) = games.value.firstOrNull { it.kind == kind && it.id == id }
    override suspend fun create(game: StoredGame) {
        games.value = games.value + game
    }

    override suspend fun update(before: StoredGame, position: String, updatedAt: Long): Boolean {
        val saved = find(before.kind, before.id) ?: return false
        if (saved.position != before.position) return false
        games.value = games.value.map { if (it.id == before.id) it.copy(position = position, updatedAt = updatedAt) else it }
        return true
    }

    override suspend fun delete(kind: GameKind, id: String) {
        games.value = games.value.filterNot { it.id == id }
    }
}

/** Replies from a queue; an empty queue means the model said nothing useful. */
internal class ScriptedOpponent(vararg replies: String) : XoOpponent {
    val replies = ArrayDeque(replies.toList())
    val prompts = mutableListOf<String>()
    val loads = mutableListOf<GameModelFile>()

    override suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit) {
        loads += model
        onProgress(1f)
    }

    override suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String {
        prompts += prompt
        return replies.removeFirstOrNull().orEmpty()
    }

    override suspend fun generate(model: GameModelFile, prompt: String, maxChars: Int): String =
        respond(model, prompt, analysis = true)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun <V : ViewModel> TestScope.withViewModel(create: () -> V, action: (V) -> Unit) {
    Dispatchers.setMain(StandardTestDispatcher(testScheduler))
    val viewModel = create()
    try {
        runCurrent()
        action(viewModel)
    } finally {
        viewModel.viewModelScope.cancel()
        runCurrent()
        Dispatchers.resetMain()
    }
}

/** Runs engine searches on the test's main dispatcher so runCurrent() waits for them. */
internal val testDispatchers = object : com.ai.tinymodels.core.common.DispatcherProvider {
    override val main get() = kotlinx.coroutines.Dispatchers.Main
    override val io get() = kotlinx.coroutines.Dispatchers.Main
    override val default get() = kotlinx.coroutines.Dispatchers.Main
}

/** A player who has never opened the daily challenge. */
internal object NoChallenges : com.ai.tinymodels.domain.daily.DailyChallengeSource {
    override val progress = flowOf(com.ai.tinymodels.domain.daily.ChallengeProgress())
    override suspend fun puzzle(date: java.time.LocalDate) = com.ai.tinymodels.domain.daily.DailyPuzzle("22630221645650", 2)
    override suspend fun update(
        change: (com.ai.tinymodels.domain.daily.ChallengeProgress) -> com.ai.tinymodels.domain.daily.ChallengeProgress
    ) = Unit
}
