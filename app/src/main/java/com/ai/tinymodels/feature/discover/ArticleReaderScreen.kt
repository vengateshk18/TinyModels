package com.ai.tinymodels.feature.discover

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import androidx.compose.foundation.verticalScroll
import com.ai.tinymodels.data.discover.ArticleBlock
import com.ai.tinymodels.data.discover.ArticleBlocks
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Full-text blog reader that works offline once an article has been opened. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArticleReaderScreen(
    onBack: () -> Unit,
    onWeb: (String) -> Unit,
    viewModel: ArticleReaderViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val blocks = state.blocks
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var restored by rememberSaveable { mutableStateOf(false) }
    var showResume by rememberSaveable { mutableStateOf(false) }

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
    val animatedProgress by animateFloatAsState(progress, spring(stiffness = Spring.StiffnessLow), label = "Read progress")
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
    val titleVisible by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        AnimatedVisibility(
                            titleVisible,
                            enter = fadeIn() + slideInVertically { it / 2 },
                            exit = fadeOut() + slideOutVertically { it / 2 }
                        ) {
                            Text(state.entry?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                        }
                    },
                    actions = {
                        if (blocks.isNotEmpty()) {
                            IconButton(enabled = state.textScale > MIN_ARTICLE_SCALE,
                                onClick = { viewModel.changeTextSize(-1) }) {
                                Icon(Icons.Filled.TextDecrease, stringResource(R.string.discover_article_text_smaller))
                            }
                            IconButton(enabled = state.textScale < MAX_ARTICLE_SCALE,
                                onClick = { viewModel.changeTextSize(1) }) {
                                Icon(Icons.Filled.TextIncrease, stringResource(R.string.discover_article_text_larger))
                            }
                            if (state.images.isNotEmpty()) OfflineImagesButton(state, online, viewModel::saveImages)
                        }
                    }
                )
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    drawStopIndicator = {}
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Crossfade(
                targetState = when {
                    blocks.isNotEmpty() -> ReaderPhase.READY
                    state.loading -> ReaderPhase.LOADING
                    else -> ReaderPhase.FAILED
                },
                label = "Article reader"
            ) { phase ->
                when (phase) {
                    ReaderPhase.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    ReaderPhase.FAILED -> ReaderMessage(
                        if (online) FeedAnimation.EMPTY else FeedAnimation.OFFLINE,
                        if (online) R.string.discover_article_error else R.string.discover_article_offline,
                        action = if (online) R.string.discover_retry else null,
                        onAction = viewModel::load,
                        onWeb = if (online) ({ onWeb("https://huggingface.co/blog/${viewModel.id}") }) else null
                    )
                    ReaderPhase.READY -> ArticleBody(state, online, list, currentBlock, viewModel)
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                showResume,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 6.dp
                ) {
                    Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.History, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.discover_article_resumed), style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = {
                            showResume = false
                            scope.launch { list.animateScrollToItem(0) }
                        }) {
                            Text(stringResource(R.string.discover_pdf_start_over),
                                color = MaterialTheme.colorScheme.inversePrimary)
                        }
                    }
                }
            }
        }
    }
}

private enum class ReaderPhase { LOADING, FAILED, READY }

@Composable
private fun OfflineImagesButton(state: ArticleReaderState, online: Boolean, onSave: () -> Unit) {
    val download = state.imageDownload
    Box(contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = when {
                download != null -> 0
                state.imagesSaved -> 1
                else -> 2
            },
            transitionSpec = { (scaleIn(initialScale = .6f) + fadeIn()) togetherWith fadeOut() },
            label = "Offline images"
        ) { phase ->
            when (phase) {
                0 -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    val shown by animateFloatAsState(download ?: 0f, label = "Image download")
                    CircularProgressIndicator(progress = { shown }, modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                }
                1 -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.CheckCircle, stringResource(R.string.discover_article_saved),
                        tint = MaterialTheme.colorScheme.primary)
                }
                else -> IconButton(enabled = online, onClick = onSave) {
                    Icon(Icons.Filled.DownloadForOffline, stringResource(R.string.discover_article_save_images))
                }
            }
        }
    }
}

@Composable
private fun ArticleBody(
    state: ArticleReaderState,
    online: Boolean,
    list: androidx.compose.foundation.lazy.LazyListState,
    currentBlock: Int,
    viewModel: ArticleReaderViewModel
) {
    val entry = state.entry ?: return
    val blocks = state.blocks
    val scale by animateFloatAsState(state.textScale, label = "Text size")
    val revealed = remember { mutableSetOf<Int>() }
    LazyColumn(
        state = list,
        modifier = Modifier.widthIn(max = DiscoverWidth.BlogReader.currentLimit()).fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (entry.thumbnail.isNotBlank()) {
                    DiscoverArtwork(entry, online, { viewModel.image(ArticleBlock.Image(it.thumbnail, "")) },
                        Modifier.fillMaxWidth().aspectRatio(1.85f).clip(RoundedCornerShape(18.dp)))
                }
                Text(entry.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() })
                if (entry.authors.isNotBlank()) {
                    Text(entry.authors, style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                }
                val left = remember(blocks, currentBlock) { ArticleBlocks.minutesLeft(blocks, currentBlock) }
                AnimatedContent(left, label = "Minutes left", transitionSpec = {
                    (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                }) { minutes ->
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.AutoStories, null, Modifier.size(16.dp))
                            Text(
                                if (minutes <= 0) stringResource(R.string.discover_article_done_short)
                                else pluralStringResource(R.plurals.discover_article_minutes_left, minutes, minutes),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(top = 4.dp))
            }
        }
        itemsIndexed(blocks, key = { index, _ -> index }) { index, block ->
            RevealOnce(index, revealed) {
                ArticleBlockView(block, scale, online, viewModel)
            }
        }
        item(key = "end") {
            val finished = !list.canScrollForward
            AnimatedVisibility(finished, enter = scaleIn(initialScale = .8f) + fadeIn()) {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.discover_article_finished), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

/** Fades and lifts a block the first time it scrolls into view, then leaves it still. */
@Composable
private fun RevealOnce(key: Int, revealed: MutableSet<Int>, content: @Composable () -> Unit) {
    val first = remember(key) { key !in revealed }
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
private fun ArticleBlockView(block: ArticleBlock, scale: Float, online: Boolean, viewModel: ArticleReaderViewModel) {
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
        is ArticleBlock.Image -> ArticleImage(block, online, viewModel)
    }
}

@Composable
private fun ArticleImage(block: ArticleBlock.Image, online: Boolean, viewModel: ArticleReaderViewModel) {
    val bitmap by produceState<Bitmap?>(null, block, online) { value = viewModel.image(block) }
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
                        Text(stringResource(if (online) R.string.discover_article_image_loading
                            else R.string.discover_article_image_offline),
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
