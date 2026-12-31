package com.ai.tinymodels.feature.discover

import androidx.activity.compose.BackHandler
import com.ai.tinymodels.core.ads.hasRead
import com.ai.tinymodels.core.ads.rememberExitAd
import com.ai.tinymodels.core.ads.ExitBreak
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import com.ai.tinymodels.core.ui.components.bottomBarInsets
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.TransformableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.Formatters
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PaperPdfScreen(onBack: () -> Unit, viewModel: PaperPdfViewModel = hiltViewModel()) {
    val online by viewModel.online.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val shareError = stringResource(R.string.discover_pdf_share_error)
    val removeError = stringResource(R.string.discover_pdf_remove_error)
    val title by produceState<String?>(null, viewModel) {
        value = loadPdf { viewModel.title() }.getOrNull()
    }
    var showOptions by remember { mutableStateOf(false) }
    var confirmRemoval by rememberSaveable { mutableStateOf(false) }
    var fileActionPending by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var cancelled by rememberSaveable { mutableStateOf(false) }
    var zoom by rememberSaveable { mutableFloatStateOf(MIN_PDF_ZOOM) }
    val zoomState = rememberTransformableState { _, factor, _, _ ->
        zoom = pdfZoom(zoom, factor)
    }
    var dimmed by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var progressPercent by remember { mutableStateOf<Int?>(null) }
    val result by produceState<Result<PaperPdf>?>(null, online, retry, cancelled) {
        if (value?.isSuccess == true || cancelled) return@produceState
        value = null
        progressPercent = null
        value = loadPdf {
            viewModel.open(online) { progress ->
                progressPercent = progress?.let { (it * 100).roundToInt() }
            }
        }
    }
    val pdf = result?.getOrNull()?.takeUnless { cancelled }
    var pagesSeen by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    val read = pdf != null && hasRead(pagesSeen.size, pdf.pageCount)
    val leaveRead = rememberExitAd(ExitBreak.FinishedReading, viewModel.id.takeIf { read })
    BackHandler(enabled = read) { leaveRead(onBack) }

    if (confirmRemoval && pdf != null) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text(stringResource(R.string.discover_pdf_remove)) },
            text = { Text(stringResource(R.string.discover_pdf_remove_confirmation)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemoval = false
                    fileActionPending = true
                    scope.launch {
                        val removed = loadPdf { viewModel.remove(pdf) }.getOrNull() == true
                        fileActionPending = false
                        if (removed) onBack() else snackbar.showSnackbar(removeError)
                    }
                }) { Text(stringResource(R.string.discover_pdf_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoval = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        snackbarHost = { SnackbarHost(snackbar, Modifier.windowInsetsPadding(bottomBarInsets)) },
        topBar = {
            TopAppBar(
                title = {
                    Text(title ?: "arXiv ${viewModel.id}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    if (pdf != null) {
                        if (viewModel.canSearch) {
                            IconButton(onClick = { searchOpen = !searchOpen }) {
                                Icon(Icons.Filled.Search, stringResource(R.string.discover_pdf_search))
                            }
                        }
                        IconButton(onClick = { dimmed = !dimmed }) {
                            Icon(
                                if (dimmed) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                stringResource(
                                    if (dimmed) R.string.discover_pdf_dim_off else R.string.discover_pdf_dim_on
                                )
                            )
                        }
                        IconButton(enabled = !fileActionPending, onClick = {
                            fileActionPending = true
                            scope.launch {
                                val shared = loadPdf { viewModel.shareCopy(pdf) }.getOrNull()
                                fileActionPending = false
                                if (shared == null || !sharePdf(context, shared)) snackbar.showSnackbar(shareError)
                            }
                        }) {
                            Icon(Icons.Filled.Share, stringResource(R.string.discover_pdf_share))
                        }
                        Box {
                            IconButton(enabled = !fileActionPending, onClick = { showOptions = true }) {
                                Icon(Icons.Filled.MoreVert, stringResource(R.string.discover_pdf_options))
                            }
                            DropdownMenu(expanded = showOptions, onDismissRequest = { showOptions = false }) {
                                val size = Formatters.formatBytes(pdf.sizeBytes, context.resources)
                                Text(
                                    stringResource(R.string.discover_pdf_download_size, size),
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.discover_pdf_remove)) },
                                    onClick = {
                                        showOptions = false
                                        confirmRemoval = true
                                    }
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(enabled = !fileActionPending, onClick = { leaveRead(onBack) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        if (pdf != null) {
            PaperPdfReader(
                pdf = pdf,
                viewModel = viewModel,
                zoom = zoom,
                zoomState = zoomState,
                onZoomChange = { zoom = it },
                dimmed = dimmed,
                searchOpen = searchOpen && viewModel.canSearch,
                onCloseSearch = { searchOpen = false },
                onPage = { page -> if (page !in pagesSeen) pagesSeen = pagesSeen + page },
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            Box(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        cancelled -> {
                            Text(stringResource(R.string.discover_pdf_cancelled))
                            TextButton(onClick = { cancelled = false }) {
                                Text(stringResource(R.string.discover_retry))
                            }
                        }
                        result == null -> {
                            PdfDownloadProgress(progressPercent)
                            TextButton(onClick = { cancelled = true }) {
                                Text(stringResource(R.string.common_cancel))
                            }
                        }
                        else -> {
                            FeedMessage(
                                if (online) FeedAnimation.EMPTY else FeedAnimation.OFFLINE,
                                stringResource(if (online) R.string.discover_pdf_error else R.string.discover_offline_title),
                                if (online) null else stringResource(R.string.discover_offline_empty),
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            ) {
                                if (online) TextButton(onClick = { retry++ }) { Text(stringResource(R.string.discover_retry)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfDownloadProgress(progressPercent: Int?) {
    val label = stringResource(R.string.discover_pdf_downloading)
    Text(label)
    val bar = Modifier.fillMaxWidth(.72f).semantics { contentDescription = label }
    if (progressPercent == null) {
        LinearProgressIndicator(modifier = bar)
    } else {
        LinearProgressIndicator(progress = { progressPercent / 100f }, modifier = bar)
        Text(stringResource(R.string.discover_pdf_download_percent, progressPercent))
    }
}

@Composable
private fun PaperPdfReader(
    pdf: PaperPdf,
    viewModel: PaperPdfViewModel,
    zoom: Float,
    zoomState: TransformableState,
    onZoomChange: (Float) -> Unit,
    dimmed: Boolean,
    searchOpen: Boolean,
    onCloseSearch: () -> Unit,
    onPage: (Int) -> Unit,
    modifier: Modifier
) {
    val pages = rememberLazyListState(initialFirstVisibleItemIndex = pdf.lastPage)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(pdf.file.path) { mutableStateOf("") }
    var cursor by remember(pdf) { mutableStateOf<PdfSearchCursor?>(null) }
    var searching by remember(pdf) { mutableStateOf(false) }
    var showJump by rememberSaveable { mutableStateOf(false) }
    var showResume by rememberSaveable(pdf.file.path) { mutableStateOf(pdf.lastPage > 0) }
    val activeQuery = pdfSearchQuery(query).takeIf { searchOpen }
    val horizontalScroll = rememberScrollState()
    val currentPage by remember(pages, pdf.pageCount) {
        derivedStateOf {
            when {
                pages.canScrollBackward && !pages.canScrollForward -> pdf.pageCount - 1
                else -> pages.firstVisibleItemIndex
            }
        }
    }
    var pagePreview by remember(pdf) { mutableStateOf<Int?>(null) }
    LaunchedEffect(pdf, pages) {
        snapshotFlow { currentPage.takeUnless { pages.isScrollInProgress || pages.layoutInfo.totalItemsCount == 0 } }
            .filterNotNull()
            .distinctUntilChanged()
            .collect {
                viewModel.recordPage(it, pdf.pageCount)
                onPage(it)
            }
    }
    LaunchedEffect(activeQuery) {
        cursor = null
        val search = activeQuery ?: return@LaunchedEffect
        delay(350)
        searching = true
        try {
            val matches = loadPdf { viewModel.search(pdf, search) }.getOrDefault(emptyList())
            cursor = PdfSearchCursor.start(matches, pages.firstVisibleItemIndex)
        } finally {
            searching = false
        }
    }
    val currentMatch = cursor?.current
    LaunchedEffect(currentMatch) {
        currentMatch?.let { pages.animateScrollToItem(it.page) }
    }
    LaunchedEffect(showResume) {
        if (showResume) {
            delay(5_000)
            showResume = false
        }
    }
    if (showJump) {
        PdfPageJumpDialog(pdf.pageCount, onDismiss = { showJump = false }) { target ->
            showJump = false
            scope.launch { pages.animateScrollToItem(target) }
            viewModel.recordPage(target, pdf.pageCount)
        }
    }
    val dimColorFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(.58f, .58f, .58f, 1f) })
    }

    Column(modifier) {
        AnimatedVisibility(
            searchOpen,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            PdfSearchBar(
                query = query,
                onQuery = { query = it.take(120) },
                cursor = cursor,
                searching = searching,
                hasQuery = activeQuery != null,
                onNext = { cursor = cursor?.next() },
                onPrevious = { cursor = cursor?.previous() },
                onClose = {
                    query = ""
                    onCloseSearch()
                }
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .background(if (dimmed) Color(0xFF202020) else MaterialTheme.colorScheme.surface)
                .transformable(state = zoomState, canPan = { false }, lockRotationOnZoomPan = true),
            contentAlignment = Alignment.TopCenter
        ) {
            val pageWidth = minOf(maxWidth, DiscoverWidth.PaperReader.currentLimit())
            Box(Modifier.fillMaxHeight().horizontalScroll(horizontalScroll)) {
                LazyColumn(
                    modifier = Modifier.width(pageWidth * zoom).fillMaxHeight(),
                    state = pages,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    items(pdf.pageCount) { page ->
                        PdfPage(
                            pdf, page, viewModel, dimColorFilter.takeIf { dimmed },
                            highlights = activeQuery?.let { q -> cursor?.let { viewModel.highlights(page, q) } }.orEmpty(),
                            selected = currentMatch?.takeIf { it.page == page }?.index
                        )
                    }
                }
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
                Row(
                    Modifier.padding(start = 14.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.History, null, Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.discover_pdf_resumed, pdf.lastPage + 1),
                        style = MaterialTheme.typography.labelLarge
                    )
                    TextButton(onClick = {
                        showResume = false
                        scope.launch { pages.animateScrollToItem(0) }
                        viewModel.recordPage(0, pdf.pageCount)
                    }) {
                        Text(stringResource(R.string.discover_pdf_start_over), color = MaterialTheme.colorScheme.inversePrimary)
                    }
                }
            }
        }
        }
        // Its colour runs on behind the pill, so no empty strip is left under it.
        Surface(tonalElevation = 2.dp) {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(bottomBarInsets).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = zoom > MIN_PDF_ZOOM,
                    onClick = { onZoomChange(pdfZoom(zoom - 1f, 1f)) }
                ) {
                    Icon(Icons.Filled.ZoomOut, stringResource(R.string.discover_zoom_out))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val shownPage = pagePreview ?: currentPage
                    val pageLabel = stringResource(R.string.discover_pdf_page_position, shownPage + 1, pdf.pageCount)
                    val goToPage = stringResource(R.string.discover_pdf_go_to_page)
                    AnimatedContent(
                        targetState = shownPage,
                        transitionSpec = {
                            val direction = if (targetState > initialState) 1 else -1
                            (slideInVertically { it * direction } + fadeIn()) togetherWith
                                (slideOutVertically { -it * direction } + fadeOut())
                        },
                        label = "PDF page number",
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .clickable(onClickLabel = goToPage) { showJump = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) { page ->
                        Text(
                            stringResource(R.string.discover_pdf_page_position, page + 1, pdf.pageCount),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    if (pdf.pageCount > 1) {
                        val jumpLabel = stringResource(R.string.discover_pdf_page_jump)
                        Slider(
                            value = shownPage.toFloat(),
                            valueRange = 0f..(pdf.pageCount - 1).toFloat(),
                            onValueChange = { value -> pagePreview = pdfPageIndex(value, pdf.pageCount) },
                            onValueChangeFinished = {
                                pagePreview?.let { target ->
                                    pages.requestScrollToItem(target)
                                    viewModel.recordPage(target, pdf.pageCount)
                                }
                                pagePreview = null
                            },
                            modifier = Modifier.semantics {
                                contentDescription = jumpLabel
                                stateDescription = pageLabel
                            }
                        )
                    }
                }
                IconButton(
                    enabled = zoom < MAX_PDF_ZOOM,
                    onClick = { onZoomChange(pdfZoom(zoom + 1f, 1f)) }
                ) {
                    Icon(Icons.Filled.ZoomIn, stringResource(R.string.discover_zoom_in))
                }
            }
        }
    }
}

@Composable
private fun PdfPage(
    pdf: PaperPdf,
    page: Int,
    viewModel: PaperPdfViewModel,
    colorFilter: ColorFilter?,
    highlights: List<List<android.graphics.RectF>> = emptyList(),
    selected: Int? = null
) {
    var retry by remember { mutableIntStateOf(0) }
    val result by produceState<Result<Bitmap>?>(null, pdf, page, retry) {
        value = null
        value = loadPdf { viewModel.page(pdf, page) }
    }
    val bitmap = result?.getOrNull()
    Crossfade(bitmap != null, label = "PDF page") { ready ->
    if (ready && bitmap != null) {
        Box(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height)) {
            Image(
                remember(bitmap) { bitmap.asImageBitmap() },
                stringResource(R.string.discover_pdf_page, page + 1),
                Modifier.fillMaxSize(),
                colorFilter = colorFilter
            )
            if (highlights.isNotEmpty()) PdfHighlights(highlights, selected, Modifier.matchParentSize())
        }
    } else {
        Box(Modifier.fillMaxWidth().aspectRatio(.77f), contentAlignment = Alignment.Center) {
            if (result == null) {
                CircularProgressIndicator()
            } else {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Column(
                        Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            stringResource(R.string.discover_pdf_page_error, page + 1),
                            textAlign = TextAlign.Center
                        )
                        TextButton(onClick = { retry++ }) {
                            Text(stringResource(R.string.discover_retry))
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun PdfHighlights(groups: List<List<android.graphics.RectF>>, selected: Int?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val pulse = rememberInfiniteTransition(label = "Search pulse")
    val glow by pulse.animateFloat(.35f, .7f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "Match glow")
    Canvas(modifier) {
        groups.forEachIndexed { index, rects ->
            val current = index == selected
            rects.forEach { rect ->
                val topLeft = Offset(rect.left * size.width, rect.top * size.height)
                val box = Size(rect.width() * size.width, rect.height() * size.height)
                val corner = CornerRadius(3.dp.toPx())
                drawRoundRect(
                    if (current) colors.tertiary.copy(alpha = glow) else colors.primary.copy(alpha = .22f),
                    topLeft, box, corner
                )
                if (current) drawRoundRect(colors.tertiary, topLeft, box, corner, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun PdfSearchBar(
    query: String,
    onQuery: (String) -> Unit,
    cursor: PdfSearchCursor?,
    searching: Boolean,
    hasQuery: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.discover_pdf_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onNext() }),
                modifier = Modifier.weight(1f).focusRequester(focus)
            )
            val count = when {
                searching -> stringResource(R.string.discover_pdf_searching)
                !hasQuery || cursor == null -> ""
                cursor.total == 0 -> stringResource(R.string.discover_pdf_search_none)
                else -> stringResource(R.string.discover_pdf_search_count, cursor.position, cursor.total)
            }
            AnimatedContent(count, label = "Search count", transitionSpec = {
                (fadeIn() + scaleIn(initialScale = .85f)) togetherWith (fadeOut() + scaleOut(targetScale = .85f))
            }, modifier = Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(it, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            val navigable = (cursor?.total ?: 0) > 0
            IconButton(enabled = navigable, onClick = onPrevious) {
                Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.discover_pdf_search_previous))
            }
            IconButton(enabled = navigable, onClick = onNext) {
                Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.discover_pdf_search_next))
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, stringResource(R.string.discover_pdf_search_close))
            }
        }
    }
}

@Composable
private fun PdfPageJumpDialog(pageCount: Int, onDismiss: () -> Unit, onJump: (Int) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val target = parsePdfPageJump(input, pageCount)
    val invalid = input.isNotBlank() && target == null
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.discover_pdf_go_to_page)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { value -> input = value.filter(Char::isDigit).take(6) },
                singleLine = true,
                isError = invalid,
                label = { Text(stringResource(R.string.discover_pdf_page_number, pageCount)) },
                supportingText = {
                    AnimatedVisibility(invalid) {
                        Text(stringResource(R.string.discover_pdf_page_invalid, pageCount))
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { target?.let(onJump) }),
                modifier = Modifier.focusRequester(focus)
            )
        },
        confirmButton = {
            TextButton(enabled = target != null, onClick = { target?.let(onJump) }) {
                Text(stringResource(R.string.discover_pdf_go))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

private fun sharePdf(context: Context, file: File): Boolean = try {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: IllegalArgumentException) {
    false
}

private suspend fun <T> loadPdf(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}
