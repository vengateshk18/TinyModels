package com.ai.tinymodels.data.addons

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Gives the small picture check the same states as the other helper models. It is quick enough to load without a worker. */
internal class PictureCheckDownload(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val total: Long,
    private val verified: suspend () -> Boolean,
    private val partial: () -> Long,
    private val freeBytes: () -> Long,
    private val download: suspend ((Long) -> Unit) -> Unit,
    private val remove: suspend () -> Unit,
) {
    private val _state = MutableStateFlow<AddOnState>(AddOnState.Missing)
    val state = _state.asStateFlow()
    private var job: Job? = null

    /** Image Studio can load it too, so look again whenever a screen opens. */
    fun refresh() {
        if (job?.isActive != true) scope.launch(dispatcher) { settle() }
    }

    private suspend fun settle() {
        val left = partial()
        _state.value = when {
            verified() -> AddOnState.Ready
            left > 0 -> AddOnState.Paused(left.coerceAtMost(total), total)
            else -> AddOnState.Missing
        }
    }

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch(dispatcher) {
            if (freeBytes() < total - partial()) { _state.value = AddOnState.Failed(noSpace = true); return@launch }
            _state.value = AddOnState.Downloading(0f, partial(), total)
            try {
                download { bytes -> _state.value = AddOnState.Downloading(bytes.toFloat() / total, bytes, total) }
                settle()
            } catch (_: TimeoutCancellationException) {
                _state.value = AddOnState.Failed(noSpace = false)
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (_: Exception) {
                _state.value = AddOnState.Failed(noSpace = false)
            }
        }
    }

    fun pause() {
        val running = job
        scope.launch(dispatcher) { running?.cancelAndJoin(); settle() }
    }

    fun remove() {
        val running = job
        scope.launch(dispatcher) { running?.cancelAndJoin(); remove.invoke(); settle() }
    }
}
