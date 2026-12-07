package com.ai.tinymodels.feature.games

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.domain.games.XoGame
import com.ai.tinymodels.domain.games.XoGameRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class GamesState(
    val history: List<XoGame>? = null,
    val historyFailed: Boolean = false,
    val deleteFailed: Boolean = false,
    val deleting: Boolean = false
)

@HiltViewModel
internal class GamesViewModel @Inject constructor(private val games: XoGameRepository) : ViewModel() {
    private val _state = MutableStateFlow(GamesState())
    val state = _state.asStateFlow()
    private var historyJob: Job? = null

    init { refresh() }

    fun refresh() {
        historyJob?.cancel()
        _state.update { it.copy(historyFailed = false) }
        historyJob = viewModelScope.launch {
            try {
                games.observeHistory().collect { history ->
                    _state.update { it.copy(history = history) }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                _state.update { it.copy(historyFailed = true) }
            }
        }
    }

    fun delete(id: String) {
        if (_state.value.deleting) return
        _state.update { it.copy(deleting = true, deleteFailed = false) }
        viewModelScope.launch {
            try {
                games.delete(id)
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
