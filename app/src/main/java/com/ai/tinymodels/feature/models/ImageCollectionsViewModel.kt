package com.ai.tinymodels.feature.models

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.data.imagegen.collections.ImageCollection
import com.ai.tinymodels.data.imagegen.collections.ImageCollectionRepository
import com.ai.tinymodels.feature.models.collections.CollectionsFeedState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lists image collections as each one is found to work, with the same rules as chat model collections. */
@HiltViewModel
class ImageCollectionsViewModel @Inject constructor(private val repository: ImageCollectionRepository) : ViewModel() {
    private val _state = MutableStateFlow(CollectionsFeedState())
    val state = _state.asStateFlow()

    init { load() }

    /** Loads the list again when it failed, or checks again only what could not be checked. */
    fun retry() {
        if (_state.value.candidates.isEmpty()) load() else {
            _state.update { it.retryingUnchecked() }
            check()
        }
    }

    private fun load() {
        if (_state.value.loadingPage) return
        _state.update { it.pageRequested() }
        viewModelScope.launch {
            when (val result = repository.all()) {
                is AppResult.Success -> {
                    _state.update { it.pageLoaded(0, result.data, hasMore = false, checkedPublishers = result.data.size) }
                    check()
                }
                is AppResult.Error -> _state.update { it.pageFailed(result.error) }
            }
        }
    }

    private fun check() = _state.value.pending.forEach { collection ->
        viewModelScope.launch {
            val works = repository.works(collection)
            _state.update { it.checked(collection.slug, works) }
        }
    }
}

/** One image collection with the models in it that run on phones. */
@HiltViewModel
class ImageCollectionViewModel @Inject constructor(
    saved: SavedStateHandle, private val repository: ImageCollectionRepository,
) : ViewModel() {
    data class UiState(val loading: Boolean = true, val content: ImageCollection? = null, val error: AppError? = null)

    private val slug: String = checkNotNull(saved["slug"])
    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.value = UiState()
        viewModelScope.launch {
            _state.value = when (val result = repository.open(slug)) {
                is AppResult.Success -> UiState(loading = false, content = result.data)
                is AppResult.Error -> UiState(loading = false, error = result.error)
            }
        }
    }
}
