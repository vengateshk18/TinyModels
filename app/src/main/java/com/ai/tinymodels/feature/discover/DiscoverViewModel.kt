package com.ai.tinymodels.feature.discover

import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import com.ai.tinymodels.data.discover.TodayPaper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverPage
import com.ai.tinymodels.data.discover.PaperEdition
import com.ai.tinymodels.data.discover.DiscoverRepository
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.DiscoverHttpFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal enum class DiscoverLoad { INITIAL, REFRESH, MORE }
internal enum class DiscoverFailure { CONNECTION, RATE_LIMIT, SOURCE }

private fun Exception.discoverFailure(): DiscoverFailure = when {
    this is DiscoverHttpFailure && status == 429 -> DiscoverFailure.RATE_LIMIT
    this is DiscoverHttpFailure -> DiscoverFailure.SOURCE
    this is java.io.IOException -> DiscoverFailure.CONNECTION
    else -> DiscoverFailure.SOURCE
}

internal data class DiscoverFeedState(
    val page: DiscoverPage? = null,
    val visible: Int = DiscoverRepository.PAGE_SIZE,
    val load: DiscoverLoad? = null,
    val failure: DiscoverFailure? = null,
    val paginationFailure: DiscoverFailure? = null
) {
    val loading get() = load != null
}

internal data class DiscoverUiState(
    val feed: DiscoverFeed,
    val online: Boolean,
    val feeds: Map<DiscoverFeed, DiscoverFeedState>,
    val search: DiscoverSearch = DiscoverSearch(),
    val query: String = "",
    val filter: PaperFilter = PaperFilter.ALL,
    val sort: PaperSort = PaperSort.DEFAULT,
    val blogQuery: String = "",
    val blogArchive: List<DiscoverEntry> = emptyList(),
    val blogSearchLoading: Boolean = false,
    val oldestBlogFirst: Boolean = false,
    val blogCategory: BlogCategory = BlogCategory.ALL,
    val blogTag: String = "",
    val edition: PaperEdition = PaperEdition.Latest,
    val savedPapers: List<DiscoverEntry> = emptyList(),
    val paperSearchOpen: Boolean = false,
    val blogSearchOpen: Boolean = false
) {
    /** Whether [feed]'s app bar shows its search field; each tab keeps its own. */
    fun searchOpen(feed: DiscoverFeed): Boolean = when (feed) {
        DiscoverFeed.PAPERS -> paperSearchOpen
        DiscoverFeed.BLOG -> blogSearchOpen
    }
}

@HiltViewModel
internal class DiscoverViewModel @Inject constructor(
    private val repository: DiscoverSource,
    network: NetworkMonitor,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val _ui = MutableStateFlow(DiscoverUiState(
        DiscoverFeed.restore(saved["discover_feed"]),
        network.isOnline.value,
        DiscoverFeed.entries.associateWith { DiscoverFeedState(visible = restoredVisible(it)) },
        query = saved["paperQuery"] ?: "",
        filter = PaperFilter.entries.firstOrNull { it.name == saved.get<String>("paperFilter") } ?: PaperFilter.ALL,
        sort = PaperSort.entries.firstOrNull { it.name == saved.get<String>("paperSort") } ?: PaperSort.DEFAULT,
        blogQuery = saved["blogQuery"] ?: "",
        oldestBlogFirst = saved["oldestBlogFirst"] ?: false,
        blogCategory = BlogCategory.entries.firstOrNull { it.name == saved.get<String>("blogCategory") } ?: BlogCategory.ALL,
        blogTag = saved["blogTag"] ?: "",
        edition = PaperEdition.restore(saved["paperEdition"]),
        paperSearchOpen = saved["paperSearchOpen"] ?: !saved.get<String>("paperQuery").isNullOrBlank(),
        blogSearchOpen = saved["blogSearchOpen"] ?: !saved.get<String>("blogQuery").isNullOrBlank()
    ))
    val ui = _ui.asStateFlow()
    private var paperLoadJob: Job? = null
    private var paperLoadGeneration = 0
    private var searchJob: Job? = null
    private var blogSearchJob: Job? = null
    private val queuedRefresh = mutableSetOf<DiscoverFeed>()

    init {
        viewModelScope.launch { repository.savedPapers().collect { papers -> _ui.update { it.copy(savedPapers = papers) } } }
        viewModelScope.launch {
            var previous: Boolean? = null
            network.isOnline.collect { connected ->
                _ui.update { it.copy(online = connected) }
                val state = _ui.value
                val feedState = state.feeds.getValue(state.feed)
                if (feedState.page == null || previous == false && connected) {
                    load(state.feed, refresh = connected)
                }
                if (connected && state.query.isNotBlank() && saved.get<String>("submittedQuery") == state.query.trim() &&
                    !state.search.loading && state.search.entries.isEmpty()) searchPapers(state.query.trim())
                if (state.blogQuery.isNotBlank() && state.blogArchive.isEmpty()) loadBlogArchive()
                previous = connected
            }
        }
    }

    fun selectEdition(edition: PaperEdition) {
        if (_ui.value.edition == edition) return
        paperLoadGeneration++
        paperLoadJob?.cancel()
        queuedRefresh.remove(DiscoverFeed.PAPERS)
        saved["paperEdition"] = edition.key
        saved["paperSort"] = PaperSort.DEFAULT.name
        saved["visible_PAPERS"] = DiscoverRepository.PAGE_SIZE
        _ui.update { state ->
            state.copy(edition = edition, sort = PaperSort.DEFAULT, feeds = state.feeds + (DiscoverFeed.PAPERS to DiscoverFeedState()))
        }
        load(DiscoverFeed.PAPERS, refresh = true)
    }

    fun setQuery(value: String) {
        if (value.trim() != _ui.value.search.query) {
            searchJob?.cancel()
            saved.remove<String>("submittedQuery")
            _ui.update { it.copy(query = value, search = DiscoverSearch()) }
        } else _ui.update { it.copy(query = value) }
        saved["paperQuery"] = value
    }

    fun setFilter(value: PaperFilter) {
        _ui.update { it.copy(filter = value) }
        saved["paperFilter"] = value.name
    }

    fun setSort(value: PaperSort) {
        _ui.update { it.copy(sort = value) }
        saved["paperSort"] = value.name
    }

    fun setBlogQuery(value: String) {
        _ui.update { it.copy(blogQuery = value) }
        saved["blogQuery"] = value
        if (value.isBlank()) {
            blogSearchJob?.cancel()
            _ui.update { it.copy(blogSearchLoading = false) }
        } else if (_ui.value.blogArchive.isEmpty()) loadBlogArchive()
    }

    private fun loadBlogArchive() {
        if (blogSearchJob?.isActive == true) return
        blogSearchJob = viewModelScope.launch {
            _ui.update { it.copy(blogSearchLoading = true) }
            try {
                delay(350)
                val archive = repository.blogArchive(_ui.value.online)
                _ui.update { it.copy(blogArchive = archive) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The currently loaded Blog pages remain searchable.
            } finally {
                _ui.update { it.copy(blogSearchLoading = false) }
            }
        }
    }

    fun setOldestBlogFirst(value: Boolean) {
        _ui.update { it.copy(oldestBlogFirst = value) }
        saved["oldestBlogFirst"] = value
    }

    fun setBlogCategory(value: BlogCategory) {
        _ui.update { it.copy(blogCategory = value) }
        saved["blogCategory"] = value.name
    }

    fun setBlogTag(value: String) {
        _ui.update { it.copy(blogTag = value) }
        saved["blogTag"] = value
    }

    fun openSearch(feed: DiscoverFeed) = setSearchOpen(feed, true)

    /** Leaving search clears that tab's query, so no hidden search keeps filtering the list. */
    fun closeSearch(feed: DiscoverFeed) {
        setSearchOpen(feed, false)
        when (feed) {
            DiscoverFeed.PAPERS -> setQuery("")
            DiscoverFeed.BLOG -> setBlogQuery("")
        }
    }

    private fun setSearchOpen(feed: DiscoverFeed, open: Boolean) {
        when (feed) {
            DiscoverFeed.PAPERS -> {
                saved["paperSearchOpen"] = open
                _ui.update { it.copy(paperSearchOpen = open) }
            }
            DiscoverFeed.BLOG -> {
                saved["blogSearchOpen"] = open
                _ui.update { it.copy(blogSearchOpen = open) }
            }
        }
    }

    fun applyPaperFilter(draft: PaperFilterDraft) {
        setFilter(draft.filter)
        selectEdition(draft.edition)
    }

    fun applyBlogFilter(draft: BlogFilterDraft) {
        setBlogCategory(draft.category)
        setBlogTag(draft.tag)
    }

    /** Returns the option behind an active-filter chip to its default. */
    fun clear(chip: DiscoverChip) = when (chip) {
        is DiscoverChip.Edition -> selectEdition(PaperEdition.Latest)
        is DiscoverChip.Show -> setFilter(PaperFilter.ALL)
        is DiscoverChip.PaperOrder -> setSort(PaperSort.DEFAULT)
        is DiscoverChip.Category -> setBlogCategory(BlogCategory.ALL)
        is DiscoverChip.Tag -> setBlogTag("")
        DiscoverChip.Oldest -> setOldestBlogFirst(false)
    }

    fun searchPapers(query: String) {
        searchJob?.cancel()
        if (query.isBlank() || !_ui.value.online) return
        saved["submittedQuery"] = query
        _ui.update { it.copy(search = DiscoverSearch(query, loading = true)) }
        searchJob = viewModelScope.launch {
            try {
                val results = repository.search(query)
                _ui.update { it.copy(search = DiscoverSearch(query, results)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _ui.update { it.copy(search = DiscoverSearch(query, failure = failure.discoverFailure())) }
            }
        }
    }

    fun select(feed: DiscoverFeed) {
        saved["discover_feed"] = feed.name
        _ui.update { it.copy(feed = feed) }
        if (_ui.value.feeds.getValue(feed).page == null) load(feed, refresh = true)
    }

    fun refresh(feed: DiscoverFeed) {
        if (_ui.value.feeds.getValue(feed).loading) queuedRefresh += feed else load(feed, refresh = true)
    }

    suspend fun artwork(entry: DiscoverEntry, target: Int = 720) = repository.thumbnail(entry, _ui.value.online, target)

    fun more(feed: DiscoverFeed) {
        val state = _ui.value.feeds.getValue(feed)
        if (state.loading) return
        val page = state.page ?: return
        val ui = _ui.value
        val size = if (feed == DiscoverFeed.BLOG) {
            val searchable = if (ui.blogQuery.isBlank()) page.entries
                else (page.entries + ui.blogArchive).distinctBy(DiscoverEntry::id)
            browseBlog(searchable, ui.blogQuery, ui.oldestBlogFirst, ui.blogCategory, ui.blogTag).size
        } else page.entries.size
        if (state.visible < size) {
            update(feed) { it.copy(visible = it.visible + DiscoverRepository.PAGE_SIZE) }
        } else if (page.next != null && _ui.value.online) {
            load(feed, refresh = false, next = page.next)
        }
    }

    private fun load(feed: DiscoverFeed, refresh: Boolean, next: Int? = null) {
        val previous = _ui.value.feeds.getValue(feed)
        if (previous.loading) return
        val kind = when {
            next != null -> DiscoverLoad.MORE
            previous.page == null -> DiscoverLoad.INITIAL
            else -> DiscoverLoad.REFRESH
        }
        val alternateEdition = _ui.value.edition.takeIf { feed == DiscoverFeed.PAPERS && it != PaperEdition.Latest }
        val generation = paperLoadGeneration
        fun isCurrent() = feed != DiscoverFeed.PAPERS || generation == paperLoadGeneration
        update(feed) { it.copy(load = kind, failure = null, paginationFailure = null) }
        val job = viewModelScope.launch {
            try {
                if (previous.page == null) {
                    val cached = if (alternateEdition == null) repository.cached(feed)
                        else repository.cachedPapers(alternateEdition)
                    if (!isCurrent()) return@launch
                    if (cached != null) update(feed) { it.copy(page = cached, load = DiscoverLoad.REFRESH) }
                }
                if ((refresh || next != null || _ui.value.feeds.getValue(feed).page == null) && _ui.value.online) {
                    val fetched = if (alternateEdition == null) repository.fetch(feed, next ?: 0)
                        else repository.fetchPapers(alternateEdition, next ?: 0)
                    if (!isCurrent()) return@launch
                    val existing = _ui.value.feeds.getValue(feed)
                    // Restored users can continue reading already loaded pages after a refresh.
                    val page = if (next == null) {
                        val oldEntries = if (fetched.next != null) existing.page?.entries.orEmpty() else emptyList()
                        val published = fetched.entries
                        val existingById = oldEntries.associateBy(DiscoverEntry::id)
                        fetched.copy(entries = (published.map { existingById[it.id]?.mergeWith(it) ?: it } + oldEntries)
                            .distinctBy(DiscoverEntry::id), updatedAt = System.currentTimeMillis())
                    } else appendPage(requireNotNull(existing.page), fetched)
                    try {
                        if (alternateEdition == null) repository.save(feed, page)
                        else repository.savePapers(alternateEdition, page)
                    } catch (_: java.io.IOException) {
                        // The in-memory copy keeps the feed and detail routes usable.
                    }
                    if (!isCurrent()) return@launch
                    update(feed) {
                        it.copy(page = page, visible = if (next == null) it.visible else maxOf(it.visible, page.entries.size))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (!isCurrent()) return@launch
                update(feed) {
                    if (next == null) it.copy(failure = failure.discoverFailure())
                    else it.copy(paginationFailure = failure.discoverFailure())
                }
            } finally {
                if (isCurrent()) {
                    update(feed) { it.copy(load = null) }
                    if (queuedRefresh.remove(feed) && _ui.value.online) load(feed, refresh = true)
                }
            }
        }
        if (feed == DiscoverFeed.PAPERS) paperLoadJob = job
    }

    private fun restoredVisible(feed: DiscoverFeed): Int =
        (saved.get<Int>("visible_${feed.name}") ?: DiscoverRepository.PAGE_SIZE).coerceAtLeast(DiscoverRepository.PAGE_SIZE)

    private fun update(feed: DiscoverFeed, block: (DiscoverFeedState) -> DiscoverFeedState) {
        val old = _ui.value.feeds.getValue(feed)
        val updated = block(old)
        if (updated.visible != old.visible) saved["visible_${feed.name}"] = updated.visible
        _ui.update { it.copy(feeds = it.feeds + (feed to updated)) }
    }
}

internal fun appendPage(previous: DiscoverPage, fetched: DiscoverPage): DiscoverPage {
    val entries = (previous.entries + fetched.entries).distinctBy(DiscoverEntry::id)
    return previous.copy(entries = entries, next = fetched.next)
}

internal data class DiscoverDetailState(
    val entry: DiscoverEntry? = null,
    /** Really the most upvoted one of the latest papers. */
    val paperOfDay: Boolean = false,
    val more: List<DiscoverEntry> = emptyList(),
    val models: List<String> = emptyList(),
    val linkedModels: List<String> = emptyList(),
    val datasets: List<String> = emptyList(),
    val spaces: List<String> = emptyList(),
    val totalModels: Int = 0,
    val totalDatasets: Int = 0,
    val totalSpaces: Int = 0,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val modelsFailed: Boolean = false
)

@HiltViewModel
internal class DiscoverDetailViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repository: DiscoverSource,
    network: NetworkMonitor
) : ViewModel() {
    private val id = saved.get<String>("id")
    val online = network.isOnline
    private val _state = MutableStateFlow(DiscoverDetailState())
    val state = _state.asStateFlow()

    private var detailJob: Job? = null
    private var loadVersion = 0

    init {
        viewModelScope.launch { online.collectLatest { reload() } }
    }

    val saved: StateFlow<Boolean> = repository.savedPapers().map { papers -> papers.any { it.id == id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleSaved() {
        val paper = _state.value.entry ?: return
        val keep = !saved.value
        viewModelScope.launch { runCatching { repository.setSaved(paper, keep) } }
    }

    fun retry() = reload()

    private fun reload() {
        val version = ++loadVersion
        detailJob?.cancel()
        detailJob = viewModelScope.launch { load(version) }
    }

    suspend fun artwork(entry: DiscoverEntry, target: Int = 1080) = repository.thumbnail(entry, online.value, target)

    private suspend fun load(version: Int) {
        _state.update { it.copy(loading = true, failed = false, modelsFailed = false) }
        try {
            val entry = _state.value.entry ?: repository.find(DiscoverFeed.PAPERS, id)
            val papers = repository.cached(DiscoverFeed.PAPERS)?.entries.orEmpty()
            _state.update {
                it.copy(entry = entry, paperOfDay = id != null && TodayPaper.pick(papers)?.id == id,
                    more = moreToRead(papers, entry ?: DiscoverEntry(id.orEmpty(), "", ""), 3))
            }
            if (id != null) {
                coroutineScope {
                    launch {
                        try {
                            val paper = repository.paper(id, entry?.thumbnail.orEmpty(), online.value)
                            if (paper != null) _state.update {
                                it.copy(entry = entry?.mergeWith(paper.entry) ?: paper.entry,
                                    linkedModels = paper.models, datasets = paper.datasets, spaces = paper.spaces,
                                    totalModels = paper.totalModels, totalDatasets = paper.totalDatasets,
                                    totalSpaces = paper.totalSpaces)
                            } else if (entry == null) _state.update { it.copy(failed = true) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            _state.update { it.copy(failed = true) }
                        }
                    }
                    launch {
                        try {
                            val models = repository.relatedModels(id, online.value)
                            _state.update { it.copy(models = models) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            _state.update { it.copy(modelsFailed = true) }
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            _state.update { it.copy(failed = true) }
        } finally {
            if (version == loadVersion) _state.update { it.copy(loading = false) }
        }
    }
}
