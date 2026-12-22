package com.ai.tinymodels.feature.models

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.network.NetworkErrorMapper
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.domain.model.CATALOG_PAGE_SIZE
import com.ai.tinymodels.domain.model.ModelFeed
import com.ai.tinymodels.domain.model.ModelFilter
import com.ai.tinymodels.domain.model.ModelSummary
import com.ai.tinymodels.domain.repository.ModelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

internal enum class BrowseKind { CHAT, IMAGE }

internal data class LocalImageBrowseState(
    val kind: BrowseKind = BrowseKind.CHAT,
    val searchOpen: Boolean = false,
    val query: String = "",
    val options: ImageBrowseOptions = ImageBrowseOptions(),
)

@HiltViewModel
class ModelListViewModel @Inject constructor(
    private val modelRepository: ModelRepository,
    private val networkMonitor: NetworkMonitor,
    private val localModelImporter: LocalModelImporter,
    private val saved: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {

    data class UiState(
        val isLoading: Boolean = false,
        val models: List<ModelSummary> = emptyList(),
        /** Typed error from the last failed fetch — drives offline vs error UI. */
        val error: AppError? = null,
        /** Mirrors the device's connectivity (kept fresh by the monitor). */
        val isOffline: Boolean = false,
        val searchQuery: String = "",
        /** True while the app bar shows the search field; kept here so it outlives a visit to a model. */
        val searchOpen: Boolean = false,
        val selectedFilter: ModelFilter = ModelFilter.ALL,
        val selectedFeed: ModelFeed = ModelFeed.POPULAR,
        val selectedTag: String? = null,
        val tagTypes: Map<String, List<String>> = emptyMap(),
        /** True when the hub may hold more matches — shows the "Load more" footer. */
        val hasMore: Boolean = false,
        /** True while "Load more" is fetching; the current list stays visible. */
        val isLoadingMore: Boolean = false,
        val isImporting: Boolean = false,
        val importProgress: ModelImportProgress? = null
    ) {
        /** Friendly, user-presentable copy for [error], as a localized resource. */
        @get:StringRes
        val errorMessageRes: Int?
            get() = error?.let(NetworkErrorMapper::friendlyMessageRes)

        /** True when the current error is simply "no connection". */
        val isOfflineError: Boolean
            get() = error is AppError.NoConnection
    }

    private val _browse = MutableStateFlow(LocalImageBrowseState(
        kind = if (com.ai.tinymodels.BuildConfig.IMAGE_STUDIO_PREVIEW)
            saved.get<BrowseKind>("browseKind") ?: BrowseKind.CHAT else BrowseKind.CHAT,
        searchOpen = saved["imageSearchOpen"] ?: false,
        query = saved["imageQuery"] ?: "",
        options = ImageBrowseOptions(saved["imageFit"] ?: false,
            saved["imageInstalled"] ?: ImageInstalledFilter.ALL, saved["imageSort"] ?: ImageBrowseSort.RECOMMENDED,
            family = saved["imageFamily"]),
    ))
    internal val browse = _browse.asStateFlow()

    internal fun setImageSearch(open: Boolean, query: String) {
        val text = if (open) query else ""
        saved["imageSearchOpen"] = open
        saved["imageQuery"] = text
        _browse.update { it.copy(searchOpen = open, query = text) }
    }

    internal fun setImageOptions(options: ImageBrowseOptions) {
        saved["imageFit"] = options.fitOnly
        saved["imageInstalled"] = options.installed
        saved["imageSort"] = options.sort
        saved["imageFamily"] = options.family
        _browse.update { it.copy(options = options) }
    }

    internal fun selectBrowseKind(kind: BrowseKind) {
        if (kind == _browse.value.kind || (kind == BrowseKind.IMAGE && !com.ai.tinymodels.BuildConfig.IMAGE_STUDIO_PREVIEW)) return
        saved["browseKind"] = kind
        _browse.update { it.copy(kind = kind) }
        if (kind == BrowseKind.CHAT) {
            // Reconnecting while Image is visible must never request Hub data in the
            // background, but the old offline screen must recover once Chat is shown.
            if (chatBrowseStarted && _uiState.value.isOfflineError && networkMonitor.isOnline.value) refresh()
            else startChatBrowse()
        }
    }

    private val _uiState = MutableStateFlow(UiState(
        searchOpen = saved["chatSearchOpen"] ?: false,
        searchQuery = saved["chatQuery"] ?: "",
        selectedFilter = saved["chatFilter"] ?: ModelFilter.ALL,
        selectedFeed = saved["chatFeed"] ?: ModelFeed.POPULAR,
        selectedTag = saved["chatTag"],
    ))
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _importToast = MutableStateFlow<String?>(null)
    val importToast: StateFlow<String?> = _importToast.asStateFlow()

    private var searchJob: Job? = null
    private var fetchJob: Job? = null

    /** Raw models fetched per branch; "Load more" grows this in page steps. */
    private var pageLimit = CATALOG_PAGE_SIZE

    /** The query behind the list on screen (or loading), so closing search knows whether to reload. */
    private var fetchedQuery = ""

    fun consumeImportToast() { _importToast.value = null }

    fun importModel(sourceUri: Uri) {
        if (_uiState.value.isImporting) return
        _uiState.update { it.copy(isImporting = true, importProgress = ModelImportProgress(0L, -1L)) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _importToast.value = localModelImporter(sourceUri) { copied, total ->
                    _uiState.update { it.copy(importProgress = ModelImportProgress(copied, total)) }
                }
            } finally {
                _uiState.update { it.copy(isImporting = false, importProgress = null) }
            }
        }
    }

    private var chatBrowseStarted = false

    init {
        if (_browse.value.kind == BrowseKind.CHAT) startChatBrowse()
        observeConnectivity()
    }

    private fun startChatBrowse() {
        if (chatBrowseStarted) return
        chatBrowseStarted = true
        refresh()
        loadTags()
    }

    private fun loadTags() {
        viewModelScope.launch {
            when (val result = modelRepository.getModelTagTypes()) {
                is AppResult.Success -> _uiState.update { it.copy(tagTypes = result.data) }
                is AppResult.Error -> Unit
            }
        }
    }

    /** Tracks connectivity and auto-retries the last failed fetch on reconnect. */
    private fun observeConnectivity() {
        viewModelScope.launch {
            var wasOnline: Boolean? = null
            networkMonitor.isOnline.collect { online ->
                _uiState.update { it.copy(isOffline = !online) }
                // Auto-retry once when we come back online after a failed fetch.
                if (wasOnline == false && online && _browse.value.kind == BrowseKind.CHAT && _uiState.value.error != null) {
                    val s = _uiState.value
                    fetch(s.searchQuery, s.selectedFilter, s.selectedFeed, s.selectedTag)
                }
                wasOnline = online
            }
        }
    }

    fun refresh() {
        val s = _uiState.value
        fetch(s.searchQuery, s.selectedFilter, s.selectedFeed, s.selectedTag)
    }

    fun openSearch() {
        saved["chatSearchOpen"] = true
        _uiState.update { it.copy(searchOpen = true) }
    }

    /** Clears the query and, if a search had already changed the list, brings back the full list. */
    fun closeSearch() {
        saved["chatSearchOpen"] = false
        saved["chatQuery"] = ""
        searchJob?.cancel()
        _uiState.update { it.copy(searchOpen = false, searchQuery = "") }
        if (fetchedQuery.isEmpty()) return
        pageLimit = CATALOG_PAGE_SIZE
        val s = _uiState.value
        fetch("", s.selectedFilter, s.selectedFeed, s.selectedTag)
    }

    /** Debounced search — waits 500ms after the user stops typing. */
    fun search(query: String) {
        saved["chatQuery"] = query
        _uiState.update { it.copy(searchQuery = query) }
        pageLimit = CATALOG_PAGE_SIZE
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(500)
            val s = _uiState.value
            fetch(query, s.selectedFilter, s.selectedFeed, s.selectedTag)
        }
    }

    fun setFilter(filter: ModelFilter) {
        saved["chatFilter"] = filter
        _uiState.update { it.copy(selectedFilter = filter) }
        pageLimit = CATALOG_PAGE_SIZE
        val s = _uiState.value
        fetch(s.searchQuery, filter, s.selectedFeed, s.selectedTag)
    }

    fun setFeed(feed: ModelFeed) {
        saved["chatFeed"] = feed
        _uiState.update { it.copy(selectedFeed = feed) }
        pageLimit = CATALOG_PAGE_SIZE
        val s = _uiState.value
        fetch(s.searchQuery, s.selectedFilter, feed, s.selectedTag)
    }

    fun setTag(tag: String?) {
        saved["chatTag"] = tag
        _uiState.update { it.copy(selectedTag = tag) }
        pageLimit = CATALOG_PAGE_SIZE
        val s = _uiState.value
        fetch(s.searchQuery, s.selectedFilter, s.selectedFeed, tag)
    }

    fun applyBrowseOptions(feed: ModelFeed, filter: ModelFilter, tag: String?) {
        saved["chatFeed"] = feed
        saved["chatFilter"] = filter
        saved["chatTag"] = tag
        _uiState.update { it.copy(selectedFeed = feed, selectedFilter = filter, selectedTag = tag) }
        pageLimit = CATALOG_PAGE_SIZE
        fetch(_uiState.value.searchQuery, filter, feed, tag)
    }

    /** Widens the fetched window by one page; driven by the "Load more" footer. */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return
        pageLimit += CATALOG_PAGE_SIZE
        fetch(state.searchQuery, state.selectedFilter, state.selectedFeed, state.selectedTag, isLoadMore = true)
    }

    private fun fetch(
        query: String,
        filter: ModelFilter,
        feed: ModelFeed = _uiState.value.selectedFeed,
        tag: String? = _uiState.value.selectedTag,
        isLoadMore: Boolean = false
    ) {
        // Last request wins: cancel any in-flight fetch so a stale response can
        // never overwrite a newer one (rapid typing, filter taps, load-more).
        fetchJob?.cancel()
        fetchedQuery = query
        fetchJob = viewModelScope.launch {
            // Fail fast when the device is offline — no point hitting the API.
            if (!networkMonitor.isOnline.value) {
                _uiState.update {
                    it.copy(isLoading = false, isLoadingMore = false, error = AppError.NoConnection())
                }
                return@launch
            }
            _uiState.update {
                it.copy(isLoading = !isLoadMore, isLoadingMore = isLoadMore, error = null)
            }
            when (val result = modelRepository.listModels(query, filter, feed, tag, pageLimit)) {
                is AppResult.Success ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            models = result.data.models.filterNot(com.ai.tinymodels.domain.model.ModelKindPolicy::isImageCandidate),
                            hasMore = result.data.hasMore
                        )
                    }
                is AppResult.Error ->
                    _uiState.update {
                        it.copy(isLoading = false, isLoadingMore = false, error = result.error)
                    }
            }
        }
    }
}
