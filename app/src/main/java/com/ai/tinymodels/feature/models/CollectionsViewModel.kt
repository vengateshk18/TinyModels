package com.ai.tinymodels.feature.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.domain.model.ModelCollection
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.CollectionFeedSupport
import com.ai.tinymodels.domain.repository.CollectionPrefillBudget
import com.ai.tinymodels.feature.models.collections.CollectionsFeedState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Loads publishers' collections a page at a time and checks each one, a few at once, so
 * the screen lists only collections that open with a model this phone can run.
 * The state itself is reduced by [CollectionsFeedState].
 */
@HiltViewModel
class CollectionsViewModel @Inject constructor(
    private val repository: ModelRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CollectionsFeedState())
    val state: StateFlow<CollectionsFeedState> = _state.asStateFlow()

    /** Fair, so collections are checked in catalog order. */
    private val checks = Semaphore(MAX_PARALLEL_CHECKS)

    /** Slugs with a check under way. Only touched on the main thread. */
    private val checking = mutableSetOf<String>()

    private val prefillBudget = CollectionPrefillBudget()
    private var prefillActive = true

    private val feedSupport = repository as? CollectionFeedSupport

    init {
        feedSupport?.let { support ->
            viewModelScope.launch {
                support.collectionPauseSeconds.collect { seconds ->
                    _state.update { it.copy(rateLimitPauseSeconds = seconds) }
                }
            }
        }
        advance()
    }

    /** Loads the next publishers' collections. */
    fun loadMore() {
        prefillActive = false
        loadNextPage()
    }

    private fun loadNextPage() {
        val current = _state.value
        if (current.loadingPage || !current.hasMore || current.pending.isNotEmpty()) return
        val page = current.nextPage
        _state.update { it.pageRequested() }
        viewModelScope.launch {
            val result = requestDuringPrefill { repository.getCollectionsPage(page) }
            _state.update { state ->
                when {
                    result is AppResult.Error && prefillActive && prefillBudget.exhausted ->
                        state.copy(loadingPage = false, automaticBudgetExhausted = true)
                    result is AppResult.Success -> state.pageLoaded(
                        page, result.data.collections, result.data.hasMore, result.data.checkedPublishers,
                    )
                    result is AppResult.Error -> state.pageFailed(result.error)
                    else -> state
                }
            }
            advance()
        }
    }

    private suspend fun <T> requestDuringPrefill(request: suspend () -> T): T =
        if (prefillActive && _state.value.collections.isEmpty()) {
            withContext(prefillBudget) { request() }
        } else {
            request()
        }

    /** Retries whatever failed: a page that did not load and collections that could not be checked. */
    fun retry() {
        if (_state.value.pageError != null) loadMore()
        retryUnchecked()
    }

    /** Checks again the collections whose check failed on the network. */
    fun retryUnchecked() {
        if (_state.value.unchecked.isEmpty()) return
        prefillActive = false
        _state.update { it.retryingUnchecked() }
        advance()
    }

    /** Starts checks for new candidates, and loads the next page while nothing can be shown. */
    private fun advance() {
        _state.value.pending.filter { checking.add(it.slug) }.forEach(::check)
        if (_state.value.needsNextPage) loadNextPage()
    }

    private fun check(collection: ModelCollection) {
        viewModelScope.launch {
            try {
                val usable = checks.withPermit { requestDuringPrefill { repository.verifyCollection(collection) } }
                checking.remove(collection.slug)
                _state.update {
                    val checked = it.checked(collection.slug, usable)
                    if (prefillActive && checked.collections.isEmpty() && prefillBudget.exhausted) {
                        checked.copy(automaticBudgetExhausted = true)
                    } else checked
                }
                if (_state.value.pending.isEmpty()) feedSupport?.flushCollectionChecks()
                advance()
            } catch (cancelled: CancellationException) {
                // The page may already have completed checks. The cache only writes
                // when dirty, so concurrent cancellation paths cannot rewrite it.
                withContext(NonCancellable) { feedSupport?.flushCollectionChecks() }
                throw cancelled
            }
        }
    }

    private companion object {
        const val MAX_PARALLEL_CHECKS = 4
    }
}
