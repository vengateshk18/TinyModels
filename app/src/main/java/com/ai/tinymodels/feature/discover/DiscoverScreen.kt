package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.feature.settings.SettingsGearButton
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.feed.FeedTopBar
import com.ai.tinymodels.core.ui.feed.FilterSortButton
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.PaperEdition
import com.ai.tinymodels.feature.daily.openNotificationSettings
import com.ai.tinymodels.feature.daily.rememberDailyOptIn
import kotlinx.coroutines.launch

@Composable
internal fun DiscoverWidth.currentLimit(): Dp {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    return limitDp(landscape)?.dp ?: Dp.Infinity
}

private const val MAX_QUERY_LENGTH = 250

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiscoverScreen(
    onEntry: (DiscoverFeed, DiscoverEntry) -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: DiscoverViewModel = hiltViewModel(),
    promptViewModel: DigestPromptViewModel = hiltViewModel()
) {
    val promptVisible by promptViewModel.visible.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val feed = ui.feed
    val state = ui.feeds.getValue(feed)
    val online = ui.online
    val entries = state.page?.entries.orEmpty()
    val query = ui.query
    val search = ui.search
    val filter = ui.filter
    val sort = ui.sort
    val blogQuery = ui.blogQuery
    val oldestBlogFirst = ui.oldestBlogFirst
    val blogMatches = remember(entries, blogQuery, oldestBlogFirst, ui.blogArchive, ui.blogCategory, ui.blogTag) {
        val searchable = if (blogQuery.isBlank()) entries else (entries + ui.blogArchive).distinctBy(DiscoverEntry::id)
        browseBlog(searchable, blogQuery, oldestBlogFirst, ui.blogCategory, ui.blogTag)
    }
    val currentSearch = search.takeIf { it.query == query.trim() }
    val visibleEntries = remember(entries, blogMatches, state.visible, feed, query, filter, sort, currentSearch, ui.savedPapers) {
        if (feed == DiscoverFeed.BLOG) blogMatches.take(state.visible) else browsePapers(
            loaded = if (filter == PaperFilter.SAVED) ui.savedPapers
                else if (query.isBlank() && filter == PaperFilter.ALL && sort == PaperSort.DEFAULT)
                entries.take(state.visible) else entries,
            remote = currentSearch?.entries.orEmpty().takeIf { filter != PaperFilter.SAVED }.orEmpty(), query = query, filter = filter, sort = sort
        )
    }
    val papers = feed == DiscoverFeed.PAPERS
    val onlySaved = papers && filter == PaperFilter.SAVED
    val filterChanged = if (papers) DiscoverOptions.papersFiltered(ui.edition, filter)
        else DiscoverOptions.blogsFiltered(ui.blogCategory, ui.blogTag)
    val sortChanged = if (papers) DiscoverOptions.papersSorted(sort) else DiscoverOptions.blogsSorted(oldestBlogFirst)
    val chips = activeFilterChips(ui)
    val shownChips = latestNonNull(chips.takeIf { it.isNotEmpty() }).orEmpty()
    val paperScroll = rememberLazyGridState()
    val blogScroll = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val scrollToTop: () -> Unit = {
        scope.launch { (if (papers) paperScroll else blogScroll).scrollToItem(0) }
    }
    val clearFilters: () -> Unit = {
        chips.forEach(viewModel::clear)
        scrollToTop()
    }
    val enableDigest = rememberDailyOptIn(DiscoverDigestNotifier.channel, promptViewModel::enable) {
        scope.launch {
            val result = snackbar.showSnackbar(resources.getString(R.string.discover_digest_permission),
                resources.getString(R.string.discover_digest_open_settings), withDismissAction = true)
            if (result == SnackbarResult.ActionPerformed) openNotificationSettings(context, DiscoverDigestNotifier.channel)
        }
    }
    var sheet by rememberSaveable { mutableStateOf<DiscoverSheet?>(null) }
    var lastEdition by rememberSaveable { mutableStateOf(ui.edition.key) }
    LaunchedEffect(ui.edition) {
        if (lastEdition != ui.edition.key) {
            paperScroll.scrollToItem(0)
            lastEdition = ui.edition.key
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            FeedTopBar(
                title = stringResource(R.string.discover_title),
                searching = ui.searchOpen(feed),
                query = if (papers) query else blogQuery,
                onQueryChange = { value ->
                    val bounded = value.take(MAX_QUERY_LENGTH)
                    if (papers) viewModel.setQuery(bounded) else viewModel.setBlogQuery(bounded)
                },
                onOpenSearch = { viewModel.openSearch(feed) },
                onCloseSearch = { viewModel.closeSearch(feed) },
                searchPlaceholder = stringResource(if (papers) R.string.discover_search else R.string.discover_blog_search),
                // Typing filters the loaded papers; the keyboard's search key also asks Hugging Face.
                onSubmit = { if (papers && online) viewModel.searchPapers(viewModel.ui.value.query.trim()) },
                actions = {
                    FilterSortButton(
                        filterChanged = filterChanged,
                        sortChanged = sortChanged,
                        onFilter = { sheet = DiscoverSheet.FILTER },
                        onSort = { sheet = DiscoverSheet.SORT },
                    )
                    IconButton(onClick = { viewModel.refresh(feed) }, enabled = online && !state.loading) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.discover_refresh))
                    }
                    SettingsGearButton(onOpenSettings)
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = feed.ordinal) {
                DiscoverFeed.entries.forEach { tab ->
                    Tab(selected = feed == tab, onClick = { viewModel.select(tab) },
                        text = { Text(stringResource(tab.label)) })
                }
            }
            AnimatedVisibility(chips.isNotEmpty()) {
                ActiveFilterRow(
                    shownChips,
                    onClear = { chip -> viewModel.clear(chip); scrollToTop() },
                    onClearAll = clearFilters,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val columns = discoverColumns(maxWidth.value)
                key(feed) {
                    PullToRefreshBox(
                        isRefreshing = state.load == DiscoverLoad.REFRESH,
                        onRefresh = { if (online) viewModel.refresh(feed) },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = if (papers) paperScroll else blogScroll,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            fullWidthItem("discover:status") {
                                Column(Modifier.fillMaxWidth().animateItem()) {
                                    Notice(promptVisible) {
                                        DigestPromptCard(enableDigest, { promptViewModel.dismiss() })
                                    }
                                    Notice(papers && currentSearch?.loading == true) {
                                        LinearProgressIndicator(Modifier.fillMaxWidth())
                                    }
                                    Notice(papers && currentSearch?.failure != null && online) {
                                        DiscoverNotice(currentSearch?.failure.notice(R.string.discover_search_error),
                                            R.string.discover_retry) { viewModel.searchPapers(query.trim()) }
                                    }
                                    Notice(!papers && ui.blogSearchLoading) {
                                        LinearProgressIndicator(Modifier.fillMaxWidth())
                                    }
                                    Notice(!online && entries.isNotEmpty()) {
                                        OfflineBanner(OfflineDetail.SAVED.message)
                                    }
                                    Notice(state.failure != null && online && entries.isNotEmpty()) {
                                        DiscoverNotice(state.failure.notice(R.string.discover_feed_error),
                                            R.string.discover_retry) { viewModel.refresh(feed) }
                                    }
                                    val updatedAt = state.page?.updatedAt?.takeIf { it > 0 }
                                    val shownUpdate = latestNonNull(updatedAt)
                                    Notice(updatedAt != null) {
                                        Text(stringResource(R.string.discover_updated,
                                            Formatters.formatRelativeTime(shownUpdate ?: 0L, LocalResources.current)),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            if (state.load == DiscoverLoad.INITIAL && entries.isEmpty() && online && !onlySaved) {
                                items(columns * 3, key = { "discover:skeleton:$it" }, contentType = { "skeleton" }) {
                                    DiscoverSkeleton(Modifier.animateItem())
                                }
                            }
                            (if (onlySaved) savedPapersMessage(visibleEntries.isEmpty(), query.isBlank()) else discoverFeedMessage(
                                feed = feed,
                                online = online,
                                loaded = state.page != null,
                                loading = state.loading,
                                failed = state.failure != null,
                                entriesEmpty = entries.isEmpty(),
                                shownEmpty = visibleEntries.isEmpty(),
                                datedEdition = ui.edition is PaperEdition.OnDate,
                                queryBlank = query.isBlank(),
                                searching = if (papers) currentSearch?.loading == true else ui.blogSearchLoading
                            ))?.let { message ->
                                fullWidthItem("discover:message:${message.name}") {
                                    DiscoverMessage(
                                        message, online, filterChanged, state.failure,
                                        onRefresh = { viewModel.refresh(feed) },
                                        onLatest = { viewModel.selectEdition(PaperEdition.Latest) },
                                        onClearFilters = clearFilters,
                                        modifier = Modifier.animateItem()
                                    )
                                }
                            }
                            itemsIndexed(visibleEntries, key = { _, entry -> entry.id }, contentType = { _, _ -> feed }) { index, entry ->
                                // Keep the ad outside the clickable card but inside its keyed row.
                                // A collapsed slot then contributes no extra grid spacing.
                                Column(Modifier.animateItem()) {
                                    DiscoverFeedCard(entry, feed, online, artwork = { viewModel.artwork(it) }) {
                                        promptViewModel.entryOpened()
                                        onEntry(feed, entry)
                                    }
                                    discoverFeedAdAfter(feed, index)?.let { placement ->
                                        key(placement, entry.id) {
                                            NativeAdSlot(placement, eligible = online)
                                        }
                                    }
                                }
                            }
                            val canPage = !onlySaved && ((if (papers) state.visible < entries.size else state.visible < blogMatches.size) ||
                                (online && state.page?.next != null))
                            val pageFailure = state.paginationFailure
                            fullWidthItem("discover:footer") {
                                Column(Modifier.fillMaxWidth().animateItem()) {
                                    Notice(pageFailure != null && online) {
                                        DiscoverNotice(pageFailure.notice(R.string.discover_page_error))
                                    }
                                    Notice(state.load == DiscoverLoad.MORE) {
                                        LinearProgressIndicator(Modifier.fillMaxWidth())
                                    }
                                    Notice(canPage && !state.loading && (!papers || query.isBlank())) {
                                        OutlinedButton(onClick = { viewModel.more(feed) }, modifier = Modifier.fillMaxWidth()) {
                                            Text(stringResource(if (pageFailure != null) R.string.discover_retry else R.string.discover_more))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    when (sheet) {
        DiscoverSheet.FILTER -> if (papers) {
            PaperFilterSheet(ui.edition, filter, onDismiss = { sheet = null }) { draft ->
                viewModel.applyPaperFilter(draft)
                sheet = null
                scrollToTop()
            }
        } else {
            val tags = remember(entries, ui.blogTag) { blogTagOptions(entries, ui.blogTag) }
            BlogFilterSheet(ui.blogCategory, ui.blogTag, tags, onDismiss = { sheet = null }) { draft ->
                viewModel.applyBlogFilter(draft)
                sheet = null
                scrollToTop()
            }
        }
        DiscoverSheet.SORT -> if (papers) {
            PaperSortSheet(sort, query, sourceOrder = ui.edition != PaperEdition.Latest, onDismiss = { sheet = null }) {
                viewModel.setSort(it)
                sheet = null
                scrollToTop()
            }
        } else {
            BlogSortSheet(oldestBlogFirst, onDismiss = { sheet = null }) {
                viewModel.setOldestBlogFirst(it)
                sheet = null
                scrollToTop()
            }
        }
        null -> Unit
    }
}

/** A grid row that spans every column: status notices, messages and the footer. */
private fun LazyGridScope.fullWidthItem(key: String, content: @Composable LazyGridItemScope.() -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key, content = content)

/** A status line that slides in and out instead of jumping the cards below it. */
@Composable
private fun ColumnScope.Notice(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible) {
        Box(Modifier.fillMaxWidth().padding(top = 12.dp)) { content() }
    }
}

/** The last non-null [value], so a notice or chip row keeps its content while it animates out. */
@Composable
private fun <T : Any> latestNonNull(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    SideEffect { if (value != null) last = value }
    return value ?: last
}

@Composable
private fun DiscoverMessage(
    message: DiscoverFeedMessage,
    online: Boolean,
    filtered: Boolean,
    failure: DiscoverFailure?,
    onRefresh: () -> Unit,
    onLatest: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clearFilters: (@Composable () -> Unit)? = if (filtered) {
        { FilledTonalButton(onClick = onClearFilters) { Text(stringResource(R.string.discover_filters_clear)) } }
    } else null
    when (message) {
        DiscoverFeedMessage.OFFLINE_EMPTY -> FeedMessage(message.animation,
            stringResource(R.string.discover_offline_title), stringResource(R.string.discover_offline_empty), modifier)
        DiscoverFeedMessage.FAILED -> FeedMessage(message.animation, stringResource(failure.notice(R.string.discover_feed_error)),
            if (failure == DiscoverFailure.CONNECTION) stringResource(R.string.state_offline_message) else null, modifier) {
            Button(onClick = onRefresh) { Text(stringResource(R.string.discover_retry)) }
        }
        DiscoverFeedMessage.EDITION_EMPTY -> FeedMessage(message.animation,
            stringResource(R.string.discover_edition_empty), modifier = modifier) {
            FilledTonalButton(onClick = onLatest) { Text(stringResource(R.string.discover_show_latest)) }
        }
        DiscoverFeedMessage.EMPTY -> FeedMessage(message.animation, stringResource(R.string.discover_empty),
            modifier = modifier) {
            FilledTonalButton(onClick = onRefresh, enabled = online) { Text(stringResource(R.string.discover_refresh)) }
        }
        DiscoverFeedMessage.NO_PAPER_MATCHES -> FeedMessage(message.animation,
            stringResource(R.string.discover_no_matches), modifier = modifier, action = clearFilters)
        DiscoverFeedMessage.NOTHING_SAVED -> FeedMessage(message.animation, stringResource(R.string.reader_saved_empty),
            stringResource(R.string.reader_saved_empty_body), modifier, clearFilters)
        DiscoverFeedMessage.NO_BLOG_MATCHES -> FeedMessage(message.animation,
            stringResource(R.string.discover_blog_no_matches), modifier = modifier, action = clearFilters)
    }
}

@Composable
internal fun DiscoverArtwork(
    entry: DiscoverEntry,
    online: Boolean,
    artwork: suspend (DiscoverEntry) -> Bitmap?,
    modifier: Modifier
) {
    val bitmap by produceState<Bitmap?>(null, entry, online) {
        value = artwork(entry)
    }
    val colors = MaterialTheme.colorScheme
    Box(modifier.background(Brush.horizontalGradient(listOf(colors.primaryContainer, colors.tertiaryContainer))),
        contentAlignment = Alignment.Center) {
        androidx.compose.animation.Crossfade(bitmap, Modifier.matchParentSize(), label = "Artwork") { image ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (image != null) {
                    Image(remember(image) { image.asImageBitmap() }, null, Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop)
                } else {
                    Icon(Icons.AutoMirrored.Filled.Article, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
internal fun DiscoverNotice(message: Int, action: Int? = null, onAction: () -> Unit = {}) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
            if (action != null) TextButton(onClick = onAction) { Text(stringResource(action)) }
        }
    }
}

private val DiscoverFeed.label: Int
    get() = if (this == DiscoverFeed.PAPERS) R.string.discover_papers else R.string.discover_blog

private fun DiscoverFailure?.notice(fallback: Int): Int =
    if (this == DiscoverFailure.RATE_LIMIT) R.string.discover_rate_limit else fallback

@Composable
private fun DiscoverSkeleton(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val pulse by rememberInfiniteTransition(label = "Skeleton").animateFloat(
        initialValue = 0.5f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "SkeletonPulse"
    )
    val loading = stringResource(R.string.discover_loading)
    Surface(
        shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = loading }
    ) {
        Column(Modifier.padding(14.dp).graphicsLayer { alpha = pulse }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SkeletonLine(0.85f, 18.dp)
            SkeletonLine(0.4f, 10.dp)
            SkeletonLine(0.95f, 12.dp)
            SkeletonLine(0.7f, 12.dp)
        }
    }
}

@Composable
private fun SkeletonLine(fraction: Float, height: Dp) {
    Spacer(Modifier.fillMaxWidth(fraction).height(height)
        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)))
}

