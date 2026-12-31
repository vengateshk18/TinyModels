package com.ai.tinymodels.feature.discover

import androidx.activity.compose.BackHandler
import com.ai.tinymodels.core.ads.rememberExitAd
import com.ai.tinymodels.core.ads.ExitBreak
import com.ai.tinymodels.core.ui.components.bottomBarInsets
import androidx.compose.ui.platform.LocalInspectionMode
import android.graphics.Bitmap
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.data.discover.ArticleBlock
import com.ai.tinymodels.data.discover.ArticleBlocks
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** What the parts of the page need. */
private class PostPage(
    val state: ArticleReaderState, val online: Boolean, val list: LazyListState, val parts: List<ArticlePart>, val part: Int?, val progress: Float, val block: Int, val ask: AskState,
    val onBack: () -> Unit, val onOptions: () -> Unit, val onContents: () -> Unit, val onShare: () -> Unit, val onPart: (ArticlePart) -> Unit,
    val onAsk: () -> Unit, val onPost: (String) -> Unit, val onTextScale: (Float) -> Unit, val onPage: (ReaderPage) -> Unit, val onSaveImages: () -> Unit,
    val artwork: suspend (DiscoverEntry) -> Bitmap?, val image: suspend (ArticleBlock.Image) -> Bitmap?
)

/** A blog post. It opens straight into its text and can be read offline once it was open. */
@Composable
internal fun ArticleReaderScreen(
    onBack: () -> Unit,
    onWeb: (String) -> Unit,
    onPost: (String) -> Unit,
    onChat: (String) -> Unit,
    viewModel: ArticleReaderViewModel = hiltViewModel(),
    askViewModel: AskTinyViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MaterialTheme(readerColors(MaterialTheme.colorScheme, state.page), MaterialTheme.shapes, MaterialTheme.typography) {
        Post(state, onBack, onWeb, onPost, onChat, viewModel, askViewModel)
    }
}

@Composable
private fun Post(
    state: ArticleReaderState, onBack: () -> Unit, onWeb: (String) -> Unit, onPost: (String) -> Unit, onChat: (String) -> Unit,
    viewModel: ArticleReaderViewModel, askViewModel: AskTinyViewModel
) {
    val online by viewModel.online.collectAsStateWithLifecycle()
    val ask by askViewModel.state.collectAsStateWithLifecycle()
    val blocks = state.blocks
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var restored by rememberSaveable { mutableStateOf(false) }
    var showResume by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    var contents by rememberSaveable { mutableStateOf(false) }

    // The header occupies the first list item, so block N is item N + 1.
    LaunchedEffect(blocks) {
        if (blocks.isEmpty() || restored) return@LaunchedEffect
        restored = true
        if (state.startBlock > 0) {
            list.scrollToItem(state.startBlock + 1)
            showResume = true
        }
    }
    val progress by remember(blocks) {
        derivedStateOf {
            val visible = list.layoutInfo.visibleItemsInfo
            val first = (list.firstVisibleItemIndex - 1).coerceAtLeast(0)
            val last = (visible.lastOrNull()?.index ?: 0) - 1
            if (blocks.isEmpty() || last < 0) 0f
            else if (!list.canScrollForward) 1f
            else articleProgress(first, last, blocks.size)
        }
    }
    val currentBlock by remember { derivedStateOf { (list.firstVisibleItemIndex - 1).coerceAtLeast(0) } }
    LaunchedEffect(blocks) {
        if (blocks.isEmpty()) return@LaunchedEffect
        // Reading isScrollInProgress inside the snapshot makes the settled position emit once scrolling stops.
        snapshotFlow { if (list.isScrollInProgress) null else currentBlock to progress }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { (block, read) -> viewModel.record(block, read) }
    }
    LaunchedEffect(showResume) {
        if (showResume) {
            delay(5_000)
            showResume = false
        }
    }
    // Reached the end during this visit.
    var finished by rememberSaveable { mutableStateOf(false) }
    if (progress >= .95f && currentBlock > 0) LaunchedEffect(Unit) { finished = true }
    val leaveRead = rememberExitAd(ExitBreak.FinishedReading, viewModel.id.takeIf { finished })
    val leave = { leaveRead(onBack) }
    BackHandler(enabled = finished, onBack = leave)
    AskTinyResult(ask, snackbar, onChat, askViewModel::opened)

    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    val title = state.entry?.title.orEmpty()
    val url = "https://huggingface.co/blog/${viewModel.id}"
    val parts = remember(blocks, title) { articleParts(blocks, title) }
    val barHeight = with(LocalDensity.current) { 110.dp.roundToPx() }
    Scaffold(containerColor = colors.surface, contentColor = colors.onSurface, snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)) { padding ->
        if (blocks.isEmpty()) {
            StatusBarIcons(light = dark)
            NoArticle(state, online, onBack, viewModel::load, { onWeb(url) }, Modifier.padding(padding))
            return@Scaffold
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val panes = readerPanes(maxWidth.value, maxHeight.value)
            val column = panes == ReaderPanes.PHONE || panes == ReaderPanes.TABLET
            val post = PostPage(
                state, online, list, parts, currentPart(parts, currentBlock), progress, currentBlock, ask, leave,
                onOptions = { options = true }, onContents = { contents = true }, onShare = { shareLink(context, title, url) },
                // Below the bar, which lies over the text while it is upright.
                onPart = { part -> contents = false; scope.launch { list.scrollToItem(part.block + 1, if (column) -barHeight else 0) } },
                onAsk = { askViewModel.aboutPost(title, blocks) }, onPost = onPost,
                onTextScale = viewModel::setTextScale, onPage = viewModel::setPage, onSaveImages = viewModel::saveImages, artwork = viewModel::artwork, image = { viewModel.image(it) }
            )
            if (column) PostColumn(post, tablet = panes == ReaderPanes.TABLET, dark) else {
                StatusBarIcons(light = dark)
                PostPanes(post, three = panes == ReaderPanes.THREE)
            }
            ReadingPill(post, showResume, showMinutes = column, Modifier.align(Alignment.BottomCenter)) {
                showResume = false
                scope.launch { list.animateScrollToItem(0) }
            }
            if (options) OptionsSheet(post) { options = false }
            if (contents) ContentsSheet(post) { contents = false }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoArticle(state: ArticleReaderState, online: Boolean, onBack: () -> Unit, onRetry: () -> Unit, onWeb: () -> Unit, modifier: Modifier) = Column(modifier.fillMaxSize()) {
    TopAppBar(
        { Text(state.entry?.title.orEmpty().ifBlank { stringResource(R.string.discover_blog) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { ReaderButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.common_back, onClick = onBack) }
    )
    if (state.loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    else ReaderMessage(
        if (online) FeedAnimation.EMPTY else FeedAnimation.OFFLINE,
        if (online) R.string.discover_article_error else R.string.discover_article_offline,
        action = if (online) R.string.discover_retry else null,
        onAction = onRetry,
        onWeb = if (online) onWeb else null
    )
}

// ---- Layouts ----

@Composable
private fun PostColumn(post: PostPage, tablet: Boolean, dark: Boolean) {
    val list = post.list
    val turn = with(LocalDensity.current) { 170.dp.roundToPx() }
    val collapsed by remember(list, turn) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > turn } }
    StatusBarIcons(light = !collapsed || dark)
    Box(Modifier.fillMaxSize()) {
        PostText(post, Modifier.fillMaxSize(), PaddingValues(bottom = 96.dp), ends = true) { PostHero(post, if (tablet) 380.dp else 300.dp, tablet) }
        Crossfade(collapsed, label = "Post bar") { solid -> if (solid) PostBar(post) else PostButtons(post, Modifier.statusBarsPadding().sides().padding(horizontal = 8.dp, vertical = 4.dp)) }
    }
}

/** Sideways: the parts of the post on the left, on a large tablet also help and other posts on the right. */
@Composable
private fun PostPanes(post: PostPage, three: Boolean) = Row(Modifier.fillMaxSize()) {
    val colors = MaterialTheme.colorScheme
    val entry = post.state.entry ?: return@Row
    val edges = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Surface(Modifier.fillMaxHeight(), color = colors.surfaceContainer) {
        Column(Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.Start + WindowInsetsSides.Top).union(bottomBarInsets)).width(if (three) 286.dp else 256.dp).padding(vertical = 6.dp)) {
            Row(Modifier.padding(horizontal = 6.dp)) {
                ReaderButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.common_back, onClick = post.onBack)
                Spacer(Modifier.weight(1f))
                ReaderButton(Icons.Filled.TextFields, R.string.reader_options, onClick = post.onOptions)
                ReaderButton(Icons.Filled.Share, R.string.reader_share, onClick = post.onShare)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (three && entry.thumbnail.isNotBlank()) DiscoverArtwork(entry, post.online, post.artwork,
                    Modifier.padding(horizontal = 18.dp).fillMaxWidth().aspectRatio(1.85f).clip(RoundedCornerShape(20.dp)))
                Text(entry.title, Modifier.padding(horizontal = 18.dp).semantics { heading() }, style = if (three) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                Contents(post)
            }
            Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator({ post.progress }, Modifier.weight(1f).height(6.dp), drawStopIndicator = {})
                Text(minutesLeft(post), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    PostText(
        // The panes beside the text already keep clear of the edges.
        post, Modifier.weight(1f).fillMaxHeight().then(if (three) Modifier else Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.End)))
            .consumeWindowInsets(edges.only(WindowInsetsSides.Horizontal)),
        edges.only(WindowInsetsSides.Vertical).asPaddingValues().let { PaddingValues(top = it.calculateTopPadding() + 18.dp, bottom = it.calculateBottomPadding() + 32.dp) }, ends = !three
    ) { Meta(post) }
    if (three) Column(
        Modifier.width(306.dp).fillMaxHeight().verticalScroll(rememberScrollState()).windowInsetsPadding(edges.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)).padding(top = 18.dp, end = 22.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tiny(if (post.progress >= 1f) TinyMood.CHEER else TinyMood.READING, Modifier.size(124.dp))
                Text(stringResource(if (post.progress >= 1f) R.string.discover_article_finished else R.string.reader_unclear), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                AskTinyButton(post.ask, R.string.reader_ask, Modifier.fillMaxWidth(), post.onAsk)
            }
        }
        NativeAdSlot(detailAds(DiscoverFeed.BLOG).second, eligible = post.online, verticalSpacing = 0.dp)
        MoreToRead(R.string.reader_next, post.state.more, post.onPost)
    }
}

/** The text itself. Lines stay short enough to read easily, however wide the screen is. */
@Composable
private fun PostText(post: PostPage, modifier: Modifier, padding: PaddingValues, ends: Boolean, header: @Composable () -> Unit) {
    val blocks = post.state.blocks
    val scale by animateFloatAsState(post.state.textScale, label = "Text size")
    val revealed = remember { mutableSetOf<Int>() }
    val adBlock = remember(blocks) { articleAdBlock(blocks) }
    val line = @Composable { content: @Composable ColumnScope.() -> Unit ->
        Box(Modifier.fillMaxWidth().sides(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
    LazyColumn(modifier, post.list, padding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "header") { header() }
        itemsIndexed(blocks, key = { index, _ -> index }) { index, block ->
            line {
                // In the item of its heading, so every block keeps its place in the list.
                if (index == adBlock) NativeAdSlot(detailAds(DiscoverFeed.BLOG).first, eligible = post.online, verticalSpacing = 0.dp)
                RevealOnce(index, revealed) { ArticleBlockView(block, scale, post.online, post.image) }
            }
        }
        if (ends) item(key = "end") {
            line {
                Finished(post)
                NativeAdSlot(detailAds(DiscoverFeed.BLOG).second, eligible = post.online, verticalSpacing = 0.dp)
                MoreToRead(R.string.reader_next, post.state.more, post.onPost)
            }
        }
    }
}

@Composable
private fun Modifier.sides(): Modifier = windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))

// ---- Header and bar ----

@Composable
private fun PostHero(post: PostPage, height: Dp, tablet: Boolean) {
    val entry = post.state.entry ?: return
    Column {
        Box(Modifier.fillMaxWidth().heightIn(min = height), contentAlignment = Alignment.BottomStart) {
            // The evening sky stays when a post has no picture, and until the picture is here.
            Box(Modifier.matchParentSize().background(EVENING))
            val picture by produceState<Bitmap?>(null, entry.thumbnail, post.online) { if (entry.thumbnail.isNotBlank()) value = post.artwork(entry) }
            Crossfade(picture, Modifier.matchParentSize(), label = "Cover") { image ->
                if (image != null) Image(remember(image) { image.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Box(Modifier.matchParentSize().background(SHADE))
            Column(Modifier.sides().padding(start = 20.dp, end = 20.dp, top = 130.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val kind = if (entry.changelog) R.string.discover_changelog else if (entry.community) R.string.discover_community else R.string.discover_blog
                Text(stringResource(kind), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color(0xFFFFD9A0))
                Text(entry.title, Modifier.semantics { heading() }, color = Color.White, fontWeight = FontWeight.Black,
                    style = if (tablet) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium)
            }
        }
        Box(Modifier.fillMaxWidth().sides(), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = 720.dp)) { Meta(post) } }
    }
}

private val EVENING = Brush.linearGradient(listOf(Color(0xFF3B2F7A), Color(0xFF7D5BB8), Color(0xFFE0935A)))

/** Dark enough at the top for the buttons and at the bottom for the title, whatever the picture is. */
private val SHADE = Brush.verticalGradient(0f to Color(0x80000000), .32f to Color(0x26000000), .5f to Color(0x40000000), 1f to Color(0xF20B0820))

@Composable
private fun Meta(post: PostPage) {
    val entry = post.state.entry ?: return
    val colors = MaterialTheme.colorScheme
    val names = remember(entry.authors) { entry.authors.split(", ").filter(String::isNotBlank) }
    val minutes = remember(post.state.blocks) { ArticleBlocks.minutesLeft(post.state.blocks, 0) }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (names.isNotEmpty()) PeopleCircles(names, colors.surface)
        Column(Modifier.weight(1f)) {
            val by = entryByline(entry)
            if (by.isNotBlank()) Text(by, style = MaterialTheme.typography.titleSmall)
            publicationDate(entry.date, LocalResources.current.configuration.locales[0])?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        }
        if (minutes > 0) Row(Modifier.background(colors.primaryContainer, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(Icons.Filled.Schedule, null, Modifier.size(16.dp), tint = colors.onPrimaryContainer)
            Text(pluralStringResource(R.plurals.discover_read_minutes, minutes, minutes), style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
        }
    }
}

@Composable
private fun PostButtons(post: PostPage, modifier: Modifier) = Row(modifier.fillMaxWidth()) {
    val plate = Color(0x990B0820)
    GlassButtons(plate, Color.White) { ReaderButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.common_back, onClick = post.onBack) }
    Spacer(Modifier.weight(1f))
    GlassButtons(plate, Color.White) { PostActions(post) }
}

@Composable
private fun PostActions(post: PostPage) {
    ReaderButton(Icons.Filled.TextFields, R.string.reader_options, onClick = post.onOptions)
    if (post.parts.isNotEmpty()) ReaderButton(Icons.AutoMirrored.Filled.FormatListBulleted, R.string.reader_contents, onClick = post.onContents)
    ReaderButton(Icons.Filled.Share, R.string.reader_share, onClick = post.onShare)
}

@Composable
private fun PostBar(post: PostPage) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().sides().heightIn(min = 56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ReaderButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.common_back, onClick = post.onBack)
            Text(post.state.entry?.title.orEmpty(), Modifier.weight(1f).padding(horizontal = 6.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            PostActions(post)
        }
        val shown by animateFloatAsState(post.progress, spring(stiffness = Spring.StiffnessLow), label = "Read progress")
        LinearProgressIndicator({ shown }, Modifier.fillMaxWidth().height(3.dp), drawStopIndicator = {})
    }
}

// ---- Around the text ----

@Composable
private fun minutesLeft(post: PostPage): String {
    val minutes = remember(post.state.blocks, post.block) { ArticleBlocks.minutesLeft(post.state.blocks, post.block) }
    return if (minutes <= 0 || post.progress >= 1f) stringResource(R.string.discover_article_done_short)
    else pluralStringResource(R.plurals.discover_article_minutes_left, minutes, minutes)
}

/** Says that reading goes on where it stopped, and later how much is left. */
@Composable
private fun ReadingPill(post: PostPage, resumed: Boolean, showMinutes: Boolean, modifier: Modifier, onStartOver: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(
        resumed || showMinutes && post.block > 0 && post.progress < 1f, modifier.windowInsetsPadding(bottomBarInsets).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()
    ) {
        Surface(shape = CircleShape, color = colors.inverseSurface, contentColor = colors.inverseOnSurface, shadowElevation = 6.dp) {
            Row(Modifier.heightIn(min = 44.dp).padding(start = 16.dp, end = if (resumed) 4.dp else 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (resumed) Icons.Filled.History else Icons.Filled.Schedule, null, Modifier.size(18.dp))
                Text(if (resumed) stringResource(R.string.discover_article_resumed) else minutesLeft(post), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge)
                if (resumed) TextButton(onStartOver) { Text(stringResource(R.string.discover_pdf_start_over), color = colors.inversePrimary) }
            }
        }
    }
}

@Composable
private fun Finished(post: PostPage) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(24.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Row(Modifier.padding(start = 18.dp, top = 12.dp, end = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.discover_article_finished), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                AskTinyButton(post.ask, R.string.reader_ask_about, onClick = post.onAsk)
            }
            Tiny(TinyMood.CHEER, Modifier.size(116.dp))
        }
    }
}

@Composable
private fun Contents(post: PostPage) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.selectableGroup()) {
        post.parts.forEachIndexed { index, part ->
            val here = index == post.part
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(if (here) colors.primaryContainer else Color.Transparent, RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                    .selectable(here, role = Role.Tab) { post.onPart(part) }.heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Coloured down to where the reader is.
                Box(Modifier.width(4.dp).fillMaxHeight().background(if (index <= (post.part ?: -1)) colors.primary else colors.outlineVariant))
                Text(part.title, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = if (here) FontWeight.Bold else null,
                    color = if (here) colors.onPrimaryContainer else colors.onSurfaceVariant)
            }
        }
    }
}

// ---- Sheets ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSheet(title: Int, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentWindowInsets = { WindowInsets(0) }, modifier = Modifier.bottomSheetTopSafePadding()
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(title), Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun ContentsSheet(post: PostPage, onDismiss: () -> Unit) = ReaderSheet(R.string.reader_contents, onDismiss) { Box(Modifier.padding(end = 20.dp)) { Contents(post) } }

@Composable
private fun OptionsSheet(post: PostPage, onDismiss: () -> Unit) = ReaderSheet(R.string.reader_options, onDismiss) {
    val state = post.state
    val colors = MaterialTheme.colorScheme
    val size = stringResource(R.string.reader_text_size)
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("A", Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.titleSmall)
            Slider(state.textScale, post.onTextScale, Modifier.weight(1f).semantics { contentDescription = size }, valueRange = MIN_ARTICLE_SCALE..MAX_ARTICLE_SCALE, steps = 3)
            Text("A", Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.headlineMedium)
        }
        Text(stringResource(R.string.reader_page_color), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((page, label) in listOf(ReaderPage.APP to R.string.reader_page_app, ReaderPage.PAPER to R.string.reader_page_paper, ReaderPage.NIGHT to R.string.reader_page_night)) {
                val chosen = page == state.page
                val look = if (page == ReaderPage.APP && !chosen) null else readerColors(colors, page)
                Surface(
                    Modifier.weight(1f).selectable(chosen, role = Role.RadioButton) { post.onPage(page) }, shape = RoundedCornerShape(18.dp),
                    color = look?.surface ?: colors.surfaceContainerHigh, contentColor = look?.onSurface ?: colors.onSurface,
                    border = BorderStroke(if (chosen) 3.dp else 1.dp, if (chosen) colors.primary else colors.outlineVariant)
                ) {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Aa", Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        if (state.images.isNotEmpty()) SaveImages(state, post.online, post.onSaveImages)
    }
}

/** Keeps the post's pictures on the phone. Its text already is. */
@Composable
private fun SaveImages(state: ArticleReaderState, online: Boolean, onSave: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val download = state.imageDownload
    Surface(onSave, enabled = online && !state.imagesSaved && download == null, shape = RoundedCornerShape(18.dp), color = colors.surfaceContainerHigh, contentColor = colors.onSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                download != null -> CircularProgressIndicator({ download }, Modifier.size(24.dp), strokeWidth = 3.dp)
                state.imagesSaved -> Icon(Icons.Filled.CheckCircle, null, tint = colors.primary)
                else -> Icon(Icons.Filled.DownloadForOffline, null)
            }
            Text(stringResource(if (state.imagesSaved) R.string.discover_article_saved else R.string.discover_article_save_images), style = MaterialTheme.typography.titleSmall)
        }
    }
}

// ---- Blocks ----

/** Fades and lifts a block the first time it scrolls into view, then leaves it still. */
@Composable
private fun RevealOnce(key: Int, revealed: MutableSet<Int>, content: @Composable () -> Unit) {
    val still = LocalInspectionMode.current
    val first = remember(key) { key !in revealed && !still }
    val alpha = remember(key) { Animatable(if (first) 0f else 1f) }
    val lift = remember(key) { Animatable(if (first) 24f else 0f) }
    LaunchedEffect(key) {
        revealed += key
        launch { alpha.animateTo(1f, tween(380)) }
        lift.animateTo(0f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
    }
    Box(Modifier.graphicsLayer {
        this.alpha = alpha.value
        translationY = lift.value * density
    }) { content() }
}

@Composable
private fun ArticleBlockView(block: ArticleBlock, scale: Float, online: Boolean, load: suspend (ArticleBlock.Image) -> Bitmap?) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    fun TextUnit.scaled() = this * scale
    when (block) {
        is ArticleBlock.Heading -> {
            val style = when (block.level) {
                1 -> type.headlineSmall
                2 -> type.titleLarge
                else -> type.titleMedium
            }
            Text(block.text, style = style.copy(fontSize = style.fontSize.scaled(), lineHeight = style.lineHeight.scaled()),
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp).semantics { heading() })
        }
        is ArticleBlock.Paragraph -> Text(block.text,
            style = type.bodyLarge.copy(fontSize = type.bodyLarge.fontSize.scaled(), lineHeight = 1.6.em))
        is ArticleBlock.Bullet -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (block.number != null) {
                Text("${block.number}.", style = type.bodyLarge.copy(fontSize = type.bodyLarge.fontSize.scaled()),
                    color = colors.primary, fontWeight = FontWeight.Bold)
            } else {
                Box(Modifier.padding(top = (10 * scale).dp).size(6.dp).background(colors.primary, CircleShape))
            }
            Text(block.text, style = type.bodyLarge.copy(fontSize = type.bodyLarge.fontSize.scaled(), lineHeight = 1.55.em))
        }
        is ArticleBlock.Code -> Surface(color = colors.surfaceContainerHighest, shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()) {
            Text(block.text, Modifier.horizontalScroll(rememberScrollState()).padding(14.dp),
                fontFamily = FontFamily.Monospace,
                style = type.bodySmall.copy(fontSize = type.bodySmall.fontSize.scaled()), softWrap = false)
        }
        is ArticleBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(colors.tertiary, RoundedCornerShape(2.dp)))
            Text(block.text, Modifier.padding(start = 14.dp),
                style = type.bodyLarge.copy(fontSize = type.bodyLarge.fontSize.scaled()), fontStyle = FontStyle.Italic,
                color = colors.onSurfaceVariant)
        }
        is ArticleBlock.Image -> ArticleImage(block, online, load)
    }
}

@Composable
private fun ArticleImage(block: ArticleBlock.Image, online: Boolean, load: suspend (ArticleBlock.Image) -> Bitmap?) {
    var failed by remember(block, online) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null, block, online) {
        value = load(block)
        failed = value == null
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Crossfade(bitmap, label = "Article image") { image ->
            if (image != null) {
                Image(remember(image) { image.asImageBitmap() }, block.caption.ifBlank { null },
                    Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1))
                        .clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Fit)
            } else {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().height(120.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(stringResource(when {
                            !online -> R.string.discover_article_image_offline
                            failed -> R.string.reader_image_failed
                            else -> R.string.discover_article_image_loading
                        }),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (block.caption.isNotBlank()) {
            Text(block.caption, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReaderMessage(animation: FeedAnimation, message: Int, action: Int?, onAction: () -> Unit, onWeb: (() -> Unit)?) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        FeedMessage(
            animation, stringResource(if (animation == FeedAnimation.OFFLINE) R.string.discover_offline_title else message),
            if (animation == FeedAnimation.OFFLINE) stringResource(message) else null
        ) {
            if (action != null) Button(onClick = onAction) { Text(stringResource(action)) }
            if (onWeb != null) TextButton(onClick = onWeb) { Text(stringResource(R.string.discover_blog_read)) }
        }
    }
}

// ---- Previews ----

@Composable
private fun PostSample(panes: ReaderPanes, mode: ThemeMode = ThemeMode.LIGHT, page: ReaderPage = ReaderPage.APP, from: Int = 0) = TinyModelsTheme(mode, AppTheme.DEFAULT, dynamicColor = false) {
    MaterialTheme(readerColors(MaterialTheme.colorScheme, page)) {
        val entry = DiscoverEntry("a/b", "Your phone is a small AI lab", "2026-12-27", authors = "Elin Karlsson", organization = "Example Lab", community = true)
        val blocks = List(3) { part ->
            listOf(
                ArticleBlock.Heading(2, listOf("Why small is enough", "What changed", "Try it in three lines")[part]),
                ArticleBlock.Paragraph("Most questions are short. A model with one billion parameters answers them in a second or two, and it fits next to your photos."),
                ArticleBlock.Bullet("Four bits per weight instead of sixteen", null), ArticleBlock.Bullet("Loading only what a reply needs", null),
                ArticleBlock.Quote("The best model is the one that is with you."), ArticleBlock.Code("val model = load(\"gemma-3-1b\")\nmodel.reply(\"Explain tides\")")
            )
        }.flatten()
        val parts = articleParts(blocks, entry.title)
        val more = listOf(entry.copy(id = "c", title = "Making voice models feel human", readingMinutes = 4), entry.copy(id = "d", title = "What 4-bit really means", readingMinutes = 7))
        val post = PostPage(
            ArticleReaderState(entry, blocks, loading = false, page = page, more = more), true, rememberLazyListState(from), parts, currentPart(parts, (from - 1).coerceAtLeast(0)), from / 19f,
            (from - 1).coerceAtLeast(0), AskState(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { null }, { null }
        )
        Surface(color = MaterialTheme.colorScheme.surface) {
            when (panes) {
                ReaderPanes.PHONE, ReaderPanes.TABLET -> PostColumn(post, panes == ReaderPanes.TABLET, dark = MaterialTheme.colorScheme.surface.luminance() < .5f)
                else -> PostPanes(post, panes == ReaderPanes.THREE)
            }
        }
    }
}

@Preview(widthDp = 390, heightDp = 820) @Composable private fun PostPhonePreview() = PostSample(ReaderPanes.PHONE)
@Preview(widthDp = 390, heightDp = 820) @Composable private fun PostNightPreview() = PostSample(ReaderPanes.PHONE, page = ReaderPage.NIGHT, from = 19)
@Preview(widthDp = 844, heightDp = 390) @Composable private fun PostSidewaysPreview() = PostSample(ReaderPanes.TWO, page = ReaderPage.PAPER, from = 7)
@Preview(widthDp = 800, heightDp = 1160) @Composable private fun PostTabletPreview() = PostSample(ReaderPanes.TABLET)
@Preview(widthDp = 1240, heightDp = 780) @Composable private fun PostTabletSidewaysPreview() = PostSample(ReaderPanes.THREE, ThemeMode.DARK, from = 7)
