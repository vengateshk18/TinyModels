package com.ai.tinymodels.feature.games

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameSessionStore
import com.ai.tinymodels.domain.games.GameStats
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class GamesState(
    val history: List<GameRecord>? = null,
    val stats: GameStats = GameStats(),
    val historyFailed: Boolean = false,
    val deleteFailed: Boolean = false,
    val deleting: Boolean = false
)

/** Every game ever played, newest first, with win rates and streaks for the Games tab. */
@HiltViewModel
internal class GamesViewModel @Inject constructor(
    private val records: GameRecordSource,
    private val store: GameSessionStore,
    private val challenge: DailyChallengeSource
) : ViewModel() {
    private val _state = MutableStateFlow(GamesState())
    val state = _state.asStateFlow()
    private var historyJob: Job? = null

    init { refresh() }

    fun refresh() {
        historyJob?.cancel()
        _state.update { it.copy(historyFailed = false) }
        historyJob = viewModelScope.launch {
            try {
                combine(records.observeRecords(), challenge.progress, ::Pair).collect { (history, progress) ->
                    val stats = GameStats.from(history, LocalDate.now(), ZoneId.systemDefault(), progress.activeDays)
                    _state.update { it.copy(history = history, stats = stats) }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                _state.update { it.copy(historyFailed = true) }
            }
        }
    }

    fun delete(record: GameRecord) {
        if (_state.value.deleting) return
        _state.update { it.copy(deleting = true, deleteFailed = false) }
        viewModelScope.launch {
            try {
                store.delete(record.kind, record.id)
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                _state.update { it.copy(deleteFailed = true) }
            } finally {
                _state.update { it.copy(deleting = false) }
            }
        }
    }
}
