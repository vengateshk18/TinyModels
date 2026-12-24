package com.ai.tinymodels.feature.daily

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.domain.daily.ChallengeMove
import com.ai.tinymodels.domain.daily.ChallengeProgress
import com.ai.tinymodels.domain.daily.ChallengeRound
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.daily.DailyClock
import com.ai.tinymodels.domain.daily.DailyPuzzle
import com.ai.tinymodels.domain.daily.StreakRepair
import com.ai.tinymodels.domain.games.ConnectFourBoard
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameStats
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ChallengeMessage { TRY_AGAIN, GOOD_MOVE }

internal data class ChallengeUi(
    val day: LocalDate? = null,
    val puzzle: DailyPuzzle? = null,
    val round: ChallengeRound? = null,
    /** What is on screen: the round's board, or a move being shown before it is answered or taken back. */
    val board: ConnectFourBoard? = null,
    val animating: Boolean = false,
    val message: ChallengeMessage? = null,
    val hintColumn: Int? = null,
    val progress: ChallengeProgress = ChallengeProgress(),
    val streak: Int = 0,
    /** Yesterday, when it can still be saved, and the streak that would come back. */
    val repairable: LocalDate? = null,
    val streakToSave: Int = 0
) {
    val solved: Boolean get() = day?.let(progress::solvedOn) == true
    val canPlay: Boolean get() = round != null && !animating && !solved
    val freeHint: Boolean get() = progress.hints == 0
}

/** Runs without any AI model: the puzzle, the defence and the hints all come from the game engine. */
@HiltViewModel
internal class DailyChallengeViewModel(
    private val source: DailyChallengeSource,
    private val games: GameRecordSource,
    private val clock: DailyClock,
    private val compute: CoroutineDispatcher
) : ViewModel() {
    @Inject constructor(source: DailyChallengeSource, games: GameRecordSource, clock: DailyClock) :
        this(source, games, clock, Dispatchers.Default)

    private val _state = MutableStateFlow(ChallengeUi())
    val state = _state.asStateFlow()
    private var loading: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            combine(source.progress, games.observeRecords().catch { emit(emptyList()) }, ::Pair).collect { (progress, records) ->
                val today = _state.value.day ?: clock.today()
                val stats = GameStats.from(records, today, clock.zone, progress.activeDays)
                val active = records.playedDays() + progress.activeDays
                val missed = StreakRepair.missedDay(active, progress.repairedDays, today)
                _state.update {
                    it.copy(
                        progress = progress.on(today), streak = stats.dayStreak, repairable = missed,
                        streakToSave = missed?.let { day ->
                            GameStats.from(records, day, clock.zone, progress.activeDays).dayStreak
                        } ?: 0
                    )
                }
            }
        }
    }

    /** Loads today's puzzle, and the next one when the screen is still open after midnight. */
    fun refresh() {
        val today = clock.today()
        if (_state.value.day == today || loading?.isActive == true) return
        loading = viewModelScope.launch {
            val puzzle = source.puzzle(today)
            val progress = source.progress.first().on(today)
            val round = withContext(compute) {
                ChallengeRound.start(puzzle).let { if (progress.solvedOn(today)) it.finished() else it }
            }
            _state.update {
                it.copy(day = today, puzzle = puzzle, round = round, board = round.board, progress = progress,
                    message = null, hintColumn = null, animating = false)
            }
        }
    }

    fun drop(column: Int) {
        val before = _state.value
        val round = before.round ?: return
        val day = before.day ?: return
        if (!before.canPlay || column !in round.board.availableColumns) return
        _state.update { it.copy(animating = true, hintColumn = null, message = null) }
        viewModelScope.launch {
            when (val move = withContext(compute) { round.play(column) }) {
                null -> _state.update { it.copy(animating = false) }
                is ChallengeMove.Wrong -> {
                    _state.update { it.copy(board = move.shown, message = ChallengeMessage.TRY_AGAIN) }
                    source.update { it.missed(day) }
                    delay(WRONG_MS)
                    _state.update { it.copy(board = round.board, animating = false) }
                }
                is ChallengeMove.Correct -> {
                    _state.update { it.copy(board = move.shown, message = ChallengeMessage.GOOD_MOVE) }
                    if (move.round.solved) source.update { it.solved(day) } else delay(REPLY_MS)
                    _state.update { it.copy(round = move.round, board = move.round.board, animating = false) }
                }
            }
        }
    }

    /** The first hint each day is free. */
    fun hint() {
        if (_state.value.freeHint) showHint()
    }

    /** Called once a reward ad has been earned. */
    fun earnedHint() = showHint()

    private fun showHint() {
        val snapshot = _state.value
        val day = snapshot.day ?: return
        val round = snapshot.round ?: return
        if (snapshot.solved || snapshot.hintColumn != null) return
        viewModelScope.launch {
            val column = withContext(compute) { round.hint() } ?: return@launch
            source.update { it.hinted(day) }
            _state.update { if (it.round == round) it.copy(hintColumn = column) else it }
        }
    }

    /** Called once a reward ad has been earned. */
    fun repairStreak() {
        val day = _state.value.repairable ?: return
        viewModelScope.launch { source.update { it.repaired(day) } }
    }

    private fun List<GameRecord>.playedDays(): Set<LocalDate> = filter { it.outcome != GameOutcome.IN_PROGRESS }
        .mapTo(mutableSetOf()) { Instant.ofEpochMilli(it.updatedAt).atZone(clock.zone).toLocalDate() }

    /** The finished board for a day that was already solved. */
    private fun ChallengeRound.finished(): ChallengeRound {
        var round = this
        while (true) {
            val column = round.hint() ?: return round
            round = (round.play(column) as? ChallengeMove.Correct ?: return round).round
        }
    }

    private companion object {
        const val WRONG_MS = 1_150L
        const val REPLY_MS = 620L
    }
}
