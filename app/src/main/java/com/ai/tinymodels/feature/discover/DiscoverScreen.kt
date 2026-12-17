package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.feature.settings.SettingsGearButton
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInBrowser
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.feed.FeedTopBar
import com.ai.tinymodels.core.ui.feed.FilterSortButton
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverFeeds
import com.ai.tinymodels.data.discover.PaperEdition
import kotlinx.coroutines.launch

@Composable
internal fun DiscoverWidth.currentLimit(): Dp {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    return limitDp(landscape)?.dp ?: Dp.Infinity
}

private const val MAX_QUERY_LENGTH = 250
/** Decode size for the 96dp card thumbnail; detail pages ask for larger artwork. */
private const val CARD_ARTWORK_PX = 400
private val CardArtworkWidth = 96.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiscoverScreen(
    onEntry: (DiscoverFeed, DiscoverEntry) -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: DiscoverViewModel = hiltViewModel()
) {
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
    val visibleEntries = remember(entries, blogMatches, state.visible, feed, query, filter, sort, currentSearch) {
        if (feed == DiscoverFeed.BLOG) blogMatches.take(state.visible) else browsePapers(
            loaded = if (query.isBlank() && filter == PaperFilter.ALL && sort == PaperSort.DEFAULT)
                entries.take(state.visible) else entries,
            remote = currentSearch?.entries.orEmpty(), query = query, filter = filter, sort = sort
        )
    }
    val papers = feed == DiscoverFeed.PAPERS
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
    var sheet by rememberSaveable { mutableStateOf<DiscoverSheet?>(null) }
    var lastEdition by rememberSaveable { mutableStateOf(ui.edition.key) }
    LaunchedEffect(ui.edition) {
        if (lastEdition != ui.edition.key) {
            paperScroll.scrollToItem(0)
            lastEdition = ui.edition.key
        }
    }
    Scaffold(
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
                val blurbLines = cardBlurbLines(LocalConfiguration.current.smallestScreenWidthDp)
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
                                        DiscoverNotice(R.string.discover_offline)
                                    }
                                    Notice(state.failure != null && online) {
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
                            if (state.load == DiscoverLoad.INITIAL && entries.isEmpty() && online) {
                                items(columns * 3, key = { "discover:skeleton:$it" }, contentType = { "skeleton" }) {
                                    DiscoverSkeleton(Modifier.animateItem())
                                }
                            }
                            discoverFeedMessage(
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
                            )?.let { message ->
                                fullWidthItem("discover:message:${message.name}") {
                                    DiscoverMessage(
                                        message, online, filterChanged,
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
                                    DiscoverCard(entry, feed, online = online, blurbLines = blurbLines,
                                        artwork = { viewModel.artwork(it, CARD_ARTWORK_PX) }) {
                                        onEntry(feed, entry)
                                    }
                                    discoverFeedAdAfter(feed, index)?.let { placement ->
                                        key(placement, entry.id) {
                                            NativeAdSlot(placement, eligible = online)
                                        }
                                    }
                                }
                            }
                            val canPage = (if (papers) state.visible < entries.size else state.visible < blogMatches.size) ||
                                (online && state.page?.next != null)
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
    onRefresh: () -> Unit,
    onLatest: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clearFilters: (@Composable () -> Unit)? = if (filtered) {
        { FilledTonalButton(onClick = onClearFilters) { Text(stringResource(R.string.discover_filters_clear)) } }
    } else null
    when (message) {
        DiscoverFeedMessage.OFFLINE_EMPTY -> FeedMessage(FeedAnimation.EMPTY,
            stringResource(R.string.discover_offline_title), stringResource(R.string.discover_offline_empty), modifier)
        DiscoverFeedMessage.EDITION_EMPTY -> FeedMessage(FeedAnimation.EMPTY,
            stringResource(R.string.discover_edition_empty), modifier = modifier) {
            FilledTonalButton(onClick = onLatest) { Text(stringResource(R.string.discover_show_latest)) }
        }
        DiscoverFeedMessage.EMPTY -> FeedMessage(FeedAnimation.EMPTY, stringResource(R.string.discover_empty),
            modifier = modifier) {
            FilledTonalButton(onClick = onRefresh, enabled = online) { Text(stringResource(R.string.discover_refresh)) }
        }
        DiscoverFeedMessage.NO_PAPER_MATCHES -> FeedMessage(FeedAnimation.EMPTY,
            stringResource(R.string.discover_no_matches), modifier = modifier, action = clearFilters)
        DiscoverFeedMessage.NO_BLOG_MATCHES -> FeedMessage(FeedAnimation.EMPTY,
            stringResource(R.string.discover_blog_no_matches), modifier = modifier, action = clearFilters)
    }
}

/** A compact row card: thumbnail on the left; date, title, byline and two tags on the right. */
@Composable
private fun DiscoverCard(
    entry: DiscoverEntry,
    feed: DiscoverFeed,
    online: Boolean,
    blurbLines: Int,
    artwork: suspend (DiscoverEntry) -> Bitmap?,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant), modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DiscoverArtwork(entry, online, artwork,
                Modifier.width(CardArtworkWidth).aspectRatio(4f / 3f).clip(RoundedCornerShape(14.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CardDateLine(entry)
                Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 3,
                    overflow = TextOverflow.Ellipsis)
                val byline = entryByline(entry)
                if (byline.isNotBlank()) {
                    Text(byline, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                val blurb = entry.takeaway.ifBlank { entry.summary }
                if (blurbLines > 0 && blurb.isNotBlank()) {
                    Text(blurb, maxLines = blurbLines, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                val tags = cardTags(entry, feed)
                if (tags.isNotEmpty()) {
                    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tags.forEach { MetadataTag(cardTagLabel(it), Modifier.weight(1f, fill = false)) }
                    }
                }
            }
        }
    }
}

/** "Dec 7, 2026 · 128 upvotes", with the date in the accent colour. */
@Composable
private fun CardDateLine(entry: DiscoverEntry) {
    val colors = MaterialTheme.colorScheme
    val date = publicationDate(entry.date, LocalResources.current.configuration.locales[0])
    val upvotes = entry.upvotes?.let { pluralStringResource(R.plurals.discover_upvotes, it, it) }
    if (date == null && upvotes == null) return
    val line = buildAnnotatedString {
        if (date != null) withStyle(SpanStyle(color = colors.primary)) { append(date) }
        if (date != null && upvotes != null) append(" · ")
        if (upvotes != null) append(upvotes)
    }
    Text(line, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun cardTagLabel(tag: CardTag): String = when (tag) {
    CardTag.Changelog -> stringResource(R.string.discover_changelog)
    CardTag.Community -> stringResource(R.string.discover_community)
    is CardTag.ReadMinutes -> pluralStringResource(R.plurals.discover_read_minutes, tag.minutes, tag.minutes)
    is CardTag.Code -> tag.stars?.let { pluralStringResource(R.plurals.discover_github_stars, it, it) }
        ?: stringResource(R.string.discover_with_code)
    CardTag.Media -> stringResource(R.string.discover_media)
    is CardTag.Comments -> pluralStringResource(R.plurals.discover_comments, tag.count, tag.count)
    is CardTag.Topic -> tag.label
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiscoverDetailScreen(
    onBack: () -> Unit,
    onModel: (String) -> Unit,
    onPdf: (String) -> Unit,
    onWeb: (String) -> Unit,
    onArticle: (String) -> Unit = {},
    viewModel: DiscoverDetailViewModel = hiltViewModel(),
    readingViewModel: DiscoverReadingViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val reading by readingViewModel.reading.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    val snackbar = androidx.compose.runtime.remember { SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val linkError = stringResource(R.string.discover_link_error)
    val context = LocalContext.current
    val copied = stringResource(R.string.discover_code_copied)
    val openLink: (String) -> Unit = { url ->
        try {
            uri.openUri(url)
        } catch (_: IllegalArgumentException) {
            scope.launch { snackbar.showSnackbar(linkError) }
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(title = { Text(stringResource(viewModel.feed.label)) }, navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                }
            })
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = DiscoverWidth.FeedAndDetail.currentLimit()).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val entry = state.entry
                if (entry != null) {
                    DiscoverArtwork(entry, online, { viewModel.artwork(it) },
                        Modifier.fillMaxWidth().aspectRatio(1.85f).clip(RoundedCornerShape(18.dp)))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DiscoverDate(entry.date)
                        entry.upvotes?.let { Upvotes(it) }
                    }
                    Text(entry.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    if (entry.authors.isNotBlank()) DiscoverAuthors(entry)
                    if (entry.organization.isNotBlank()) {
                        Text(entry.organization, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    EntryMetadata(entry, viewModel.feed)
                    val (firstAd, secondAd) = detailAds(viewModel.feed)
                    // Reading actions and the original-source link separate the two
                    // slots even on short entries without an abstract or preview.
                    NativeAdSlot(firstAd, eligible = online)
                    if (viewModel.feed == DiscoverFeed.PAPERS) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onPdf(entry.id) }) {
                                Icon(Icons.Filled.PictureAsPdf, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                val position = reading.pdf
                                androidx.compose.animation.AnimatedContent(position, label = "PDF button") { saved ->
                                    Text(when {
                                        saved == null -> stringResource(R.string.discover_pdf)
                                        saved.finished -> stringResource(R.string.discover_pdf_finished)
                                        else -> stringResource(R.string.discover_pdf_continue, saved.page + 1, saved.pageCount)
                                    })
                                }
                            }
                            OutlinedButton(enabled = online, onClick = { onWeb(entry.arxivUrl) }) {
                                Text(stringResource(R.string.discover_arxiv))
                            }
                        }
                        ReadingProgressBar(reading.pdf?.progress)
                        PaperLink(stringResource(R.string.discover_original), online, external = true) {
                            openLink(entry.url(viewModel.feed))
                        }
                        entry.projectPage?.let { url ->
                            PaperLink(stringResource(R.string.discover_project), online) { onWeb(url) }
                        }
                        entry.githubRepo?.let { url ->
                            PaperLink(stringResource(R.string.discover_github), online) { onWeb(url) }
                        }
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(12.dp)) {
                            Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("arXiv:${entry.id}", Modifier.weight(1f), fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("arXiv", entry.id))
                                    scope.launch { snackbar.showSnackbar(copied) }
                                }) { Icon(Icons.Filled.ContentCopy, stringResource(R.string.discover_copy_code)) }
                            }
                        }
                        if (entry.takeaway.isNotBlank()) {
                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text(stringResource(R.string.discover_takeaway), style = MaterialTheme.typography.titleSmall)
                                    Text(entry.takeaway, style = MaterialTheme.typography.bodyLarge)
                                    if (entry.takeawayModel.isNotBlank()) {
                                        Text(stringResource(R.string.discover_generated_by, entry.takeawayModel),
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    } else {
                        val url = entry.url(DiscoverFeed.BLOG)
                        val linkCopied = stringResource(R.string.discover_blog_copied)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = online || reading.articleOffline, onClick = { onArticle(entry.id) }) {
                                Icon(Icons.AutoMirrored.Filled.Article, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(when (reading.articleProgress) {
                                    null -> R.string.discover_article_read
                                    1f -> R.string.discover_article_read_again
                                    else -> R.string.discover_article_continue
                                }))
                            }
                            OutlinedButton(enabled = online, onClick = { onWeb(url) }) {
                                Text(stringResource(R.string.discover_blog_read))
                            }
                            OutlinedButton(onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText(entry.title, url))
                                scope.launch { snackbar.showSnackbar(linkCopied) }
                            }) {
                                Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.discover_blog_copy))
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(reading.articleOffline,
                            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandHorizontally()) {
                            MetadataTag(stringResource(R.string.discover_article_offline_ready))
                        }
                        ReadingProgressBar(reading.articleProgress)
                        PaperLink(stringResource(R.string.discover_original), online, external = true) { openLink(url) }
                    }
                    if (entry.summary.isNotBlank()) {
                        Text(stringResource(R.string.discover_abstract), style = MaterialTheme.typography.titleLarge)
                        Text(entry.summary, style = MaterialTheme.typography.bodyLarge)
                    }
                    state.article?.let { article ->
                        Text(stringResource(R.string.discover_preview), style = MaterialTheme.typography.titleLarge)
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                article.lineSequence().filter(String::isNotBlank).forEach {
                                    Text(it, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                    NativeAdSlot(secondAd, eligible = online)
                }
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!online) {
                    DiscoverNotice(if (entry == null || (viewModel.feed == DiscoverFeed.BLOG && state.article == null))
                        R.string.discover_offline_empty else R.string.discover_offline)
                } else if (state.failed) {
                    DiscoverNotice(R.string.discover_detail_error, R.string.discover_retry, viewModel::retry)
                }
                if (state.modelsFailed && online) {
                    DiscoverNotice(R.string.discover_models_error, R.string.discover_retry, viewModel::retry)
                }
                PaperResourcesSection(R.string.discover_related, state.models, online, onOpen = onModel)
                val hubUrl = state.entry?.takeIf { viewModel.feed == DiscoverFeed.PAPERS }?.url(DiscoverFeed.PAPERS)
                val browseResources = hubUrl?.let { link -> { openLink(link) } }
                PaperResourcesSection(R.string.discover_linked_models, state.linkedModels.filterNot(state.models::contains),
                    online, state.totalModels - state.linkedModels.count(state.models::contains), browseResources) { onWeb("https://huggingface.co/$it") }
                PaperResourcesSection(R.string.discover_datasets, state.datasets, online, state.totalDatasets,
                    browseResources) { onWeb("https://huggingface.co/datasets/$it") }
                PaperResourcesSection(R.string.discover_spaces, state.spaces, online, state.totalSpaces,
                    browseResources) { onWeb("https://huggingface.co/spaces/$it") }
            }
        }
    }
}

@Composable
private fun ReadingProgressBar(progress: Float?) {
    androidx.compose.animation.AnimatedVisibility(progress != null && progress > 0f,
        enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn()) {
        val shown = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(progress) {
            shown.animateTo(progress ?: 0f, androidx.compose.animation.core.tween(900))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LinearProgressIndicator(progress = { shown.value }, modifier = Modifier.weight(1f).height(6.dp),
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
            Text("${(shown.value * 100).toInt()}%", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DiscoverDate(date: String) {
    val formatted = publicationDate(date, LocalResources.current.configuration.locales[0]) ?: return
    Text(formatted, style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun DiscoverNotice(message: Int, action: Int? = null, onAction: () -> Unit = {}) {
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

@Composable
private fun Upvotes(count: Int) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(14.dp))
            Text(pluralStringResource(R.plurals.discover_upvotes, count, count), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun DiscoverAuthors(entry: DiscoverEntry) {
    val authors = remember(entry.authors) { entry.authors.split(", ").filter(String::isNotBlank) }
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.discover_authors), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val visible = if (expanded) authors else authors.take(6)
            visible.forEach { author ->
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(8.dp)) {
                    Text(author, Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (authors.size > 6) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) stringResource(R.string.discover_fewer_authors)
                    else pluralStringResource(R.plurals.discover_more_authors, authors.size - 6, authors.size - 6))
            }
        }
    }
}

@Composable
private fun PaperLink(label: String, enabled: Boolean, external: Boolean = false, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        color = if (external) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(if (external) Icons.Filled.OpenInBrowser else Icons.AutoMirrored.Filled.ArrowForward, null,
                Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PaperResourcesSection(
    title: Int,
    ids: List<String>,
    online: Boolean,
    total: Int = ids.size,
    onPublisher: (() -> Unit)? = null,
    onOpen: (String) -> Unit
) {
    val safeIds = ids.filter(DiscoverFeeds::isRepoId)
    if (total == 0 && safeIds.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                if (total > 0) MetadataTag(java.text.NumberFormat.getIntegerInstance().format(total))
            }
            safeIds.forEach { id -> PaperLink(id, online) { onOpen(id) } }
            if (total > safeIds.size && onPublisher != null) {
                TextButton(enabled = online, onClick = onPublisher) {
                    Text(stringResource(R.string.discover_original))
                }
            }
        }
    }
}

private fun DiscoverFailure?.notice(fallback: Int): Int =
    if (this == DiscoverFailure.RATE_LIMIT) R.string.discover_rate_limit else fallback

/** A pulsing placeholder shaped like [DiscoverCard] while the first page loads. */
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
        Row(Modifier.padding(12.dp).graphicsLayer { alpha = pulse }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.width(CardArtworkWidth).aspectRatio(4f / 3f)
                .background(colors.surfaceVariant, RoundedCornerShape(14.dp)))
            Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonLine(0.4f, 10.dp)
                SkeletonLine(0.95f, 14.dp)
                SkeletonLine(0.7f, 14.dp)
                SkeletonLine(0.5f, 10.dp)
            }
        }
    }
}

@Composable
private fun SkeletonLine(fraction: Float, height: Dp) {
    Spacer(Modifier.fillMaxWidth(fraction).height(height)
        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)))
}

@Composable
private fun EntryMetadata(entry: DiscoverEntry, feed: DiscoverFeed) {
    val tags = entry.tags.take(3)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (feed == DiscoverFeed.BLOG) {
            if (entry.changelog) MetadataTag(stringResource(R.string.discover_changelog))
            else if (entry.community) MetadataTag(stringResource(R.string.discover_community))
            entry.readingMinutes?.let { MetadataTag(pluralStringResource(R.plurals.discover_read_minutes, it, it)) }
        } else {
            val date = publicationDate(entry.submittedAt, LocalResources.current.configuration.locales[0])
            if (date != null) MetadataTag(stringResource(R.string.discover_submission_date, date))
            if (entry.githubRepo != null) {
                val stars = entry.githubStars
                MetadataTag(if (stars == null) stringResource(R.string.discover_with_code)
                    else pluralStringResource(R.plurals.discover_github_stars, stars, stars))
            }
            if (entry.hasMedia) MetadataTag(stringResource(R.string.discover_media))
        }
        entry.comments?.takeIf { it > 0 }?.let { MetadataTag(pluralStringResource(R.plurals.discover_comments, it, it)) }
        tags.forEach { MetadataTag(it) }
    }
}

@Composable
private fun MetadataTag(label: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier) {
        Text(label, Modifier.padding(horizontal = 7.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
