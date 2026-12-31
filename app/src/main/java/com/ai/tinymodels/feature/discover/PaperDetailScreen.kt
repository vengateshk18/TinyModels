package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.core.ui.components.bottomBarInsets
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import androidx.compose.ui.tooling.preview.Preview
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverFeeds
import com.ai.tinymodels.feature.web.LinkTarget
import com.ai.tinymodels.feature.web.LocalLinkOpener
import com.ai.tinymodels.feature.web.linkTarget
import java.text.NumberFormat
import kotlinx.coroutines.launch

/** Everything the parts of the page need, so each layout can place them as it likes. */
private class PaperPage(
    val entry: DiscoverEntry, val state: DiscoverDetailState, val online: Boolean, val cover: Bitmap?, val coverTop: Bitmap?, val position: PdfReadingPosition?, val saved: Boolean, val ask: AskState,
    val onBack: () -> Unit, val onRead: () -> Unit, val onAsk: () -> Unit, val onSave: () -> Unit, val onShare: () -> Unit, val onCopyId: () -> Unit,
    val onModel: (String) -> Unit, val onPaper: (String) -> Unit, val onLink: (String) -> Unit, val onRetry: () -> Unit
)

/** One paper: its cover and a short answer first, reading and asking always within reach. */
@Composable
internal fun PaperDetailScreen(
    onBack: () -> Unit,
    onModel: (String) -> Unit,
    onPdf: (String) -> Unit,
    onPaper: (String) -> Unit,
    onChat: (String) -> Unit,
    viewModel: DiscoverDetailViewModel = hiltViewModel(),
    readingViewModel: DiscoverReadingViewModel = hiltViewModel(),
    pdf: PaperPdfViewModel = hiltViewModel(),
    askViewModel: AskTinyViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val reading by readingViewModel.reading.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val ask by askViewModel.state.collectAsStateWithLifecycle()
    val links = LocalLinkOpener.current
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val linkError = stringResource(R.string.discover_link_error)
    val copied = stringResource(R.string.discover_code_copied)
    // The real first page as soon as the PDF is on the phone: after reading it or asking about it.
    val cover by produceState<Bitmap?>(null, reading.pdf != null, ask.working) { if (value == null && !ask.working) value = pdf.cover() }
    AskTinyResult(ask, snackbar, onChat, askViewModel::opened)

    val entry = state.entry
    // Until then the picture from the list, which is the upper half of that page.
    val coverTop by produceState<Bitmap?>(null, entry?.thumbnail, online) { if (value == null && entry != null) value = viewModel.artwork(entry, 540) }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)
    ) { padding ->
        if (entry == null) {
            NoPaper(state, online, onBack, viewModel::retry, Modifier.padding(padding))
            return@Scaffold
        }
        val page = PaperPage(
            entry, state, online, cover, coverTop, reading.pdf, saved, ask, onBack, onRead = { onPdf(entry.id) },
            onAsk = { askViewModel.aboutPaper(entry.title) { progress -> pdf.open(online, progress).file } },
            onSave = viewModel::toggleSaved, onShare = { shareLink(context, entry.title, entry.url(DiscoverFeed.PAPERS)) },
            onCopyId = {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("arXiv", entry.id))
                scope.launch { snackbar.showSnackbar(copied) }
            },
            onModel = onModel, onPaper = onPaper,
            onLink = { url -> if (linkTarget(url) == LinkTarget.Blocked) scope.launch { snackbar.showSnackbar(linkError) } else links.open(url) },
            onRetry = viewModel::retry
        )
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            when (val panes = readerPanes(maxWidth.value, maxHeight.value)) {
                ReaderPanes.PHONE, ReaderPanes.TABLET -> PaperColumn(page, wide = panes == ReaderPanes.TABLET)
                ReaderPanes.TWO, ReaderPanes.THREE -> PaperPanes(page, three = panes == ReaderPanes.THREE)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoPaper(state: DiscoverDetailState, online: Boolean, onBack: () -> Unit, onRetry: () -> Unit, modifier: Modifier) = Column(modifier.fillMaxSize()) {
    TopAppBar({ Text(stringResource(R.string.discover_papers)) }, navigationIcon = { ReaderButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.common_back, onClick = onBack) })
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        when {
            state.loading -> CircularProgressIndicator()
            !online -> FeedMessage(FeedAnimation.OFFLINE, stringResource(R.string.discover_offline_title), stringResource(R.string.discover_offline_empty))
            else -> FeedMessage(FeedAnimation.EMPTY, stringResource(R.string.discover_detail_error), stringResource(R.string.state_offline_message)) {
                Button(onRetry) { Text(stringResource(R.string.discover_retry)) }
            }
        }
    }
}

// ---- Layouts ----

/** Upright: everything below each other, on a tablet in two columns under the header. */
@Composable
private fun PaperColumn(page: PaperPage, wide: Boolean) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    var dock by remember { mutableIntStateOf(0) }
    val collapseAt = with(density) { 200.dp.toPx() }
    val collapsed by remember(scroll, collapseAt) { derivedStateOf { scroll.value > collapseAt } }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(Modifier.fillMaxWidth().heroBackground().statusBarsPadding().sidePadding().padding(top = 60.dp, bottom = 18.dp)) {
                if (wide) Row(Modifier.padding(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaperCover(page, 184.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        PaperTitle(page, MaterialTheme.typography.headlineLarge)
                        Byline(page.entry)
                        Facts(page)
                        Actions(page, Modifier.fillMaxWidth())
                    }
                } else Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        PaperCover(page, 116.dp)
                        PaperTitle(page, MaterialTheme.typography.titleLarge, Modifier.weight(1f))
                    }
                    Byline(page.entry)
                    Facts(page)
                }
            }
            Column(Modifier.sidePadding().padding(horizontal = if (wide) 32.dp else 16.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Notices(page)
                Takeaway(page)
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(18.dp)) { Abstract(page.entry, short = false); Authors(page.entry); ArxivCard(page) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) { TryIt(page); FirstAd(page); More(page) }
                } else {
                    FirstAd(page)
                    Abstract(page.entry, short = true)
                    TryIt(page)
                    ArxivCard(page)
                    Authors(page.entry)
                    More(page)
                }
                SecondAd(page)
            }
            // Room for the buttons that lie over the end of the page. On a tablet they are not measured before they show.
            Spacer(if (wide && dock == 0) Modifier.navigationBarsPadding().height(88.dp) else Modifier.height(with(density) { dock.toDp() }))
        }
        PaperBar(page, collapsed)
        // On a tablet the buttons stand in the header, and come back here once it has scrolled away.
        if (!wide || collapsed) Surface(
            Modifier.align(Alignment.BottomCenter).onSizeChanged { dock = it.height }.windowInsetsPadding(bottomBarInsets).sidePadding().padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 8.dp).widthIn(max = 560.dp),
            shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp
        ) { Actions(page, Modifier.padding(8.dp)) }
    }
}

/** Sideways: the cover and the buttons stay, the text scrolls beside them. A large tablet also shows what to try. */
@Composable
private fun PaperPanes(page: PaperPage, three: Boolean) = Row(Modifier.fillMaxSize()) {
    val edges = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Column(
        // The camera hole gets its own room and takes none from the panel.
        Modifier.fillMaxHeight().heroBackground().windowInsetsPadding(edges.only(WindowInsetsSides.Start + WindowInsetsSides.Top).union(bottomBarInsets))
            .width(if (three) 350.dp else 320.dp).padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)
    ) {
        PaperButtons(page)
        // On a low phone the middle scrolls, so the buttons below are never pushed out.
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(vertical = 10.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                if (three) {
                    PaperCover(page, 206.dp, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 14.dp))
                    Byline(page.entry)
                } else Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaperCover(page, 88.dp)
                    PaperTitle(page, MaterialTheme.typography.titleMedium, Modifier.weight(1f))
                }
                Facts(page)
            }
        }
        if (three) Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadButton(page, Modifier.fillMaxWidth())
            AskTinyButton(page.ask, R.string.reader_ask_about, Modifier.fillMaxWidth(), page.onAsk)
        } else Actions(page, Modifier.padding(horizontal = 8.dp))
    }
    val scrolling = @Composable { modifier: Modifier, content: @Composable ColumnScope.() -> Unit ->
        Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()).windowInsetsPadding(edges.only(WindowInsetsSides.Vertical)).padding(vertical = 18.dp), Arrangement.spacedBy(18.dp), content = content)
    }
    val end = Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.End))
    if (three) {
        scrolling(Modifier.weight(1f).padding(horizontal = 32.dp)) {
            PaperTitle(page, MaterialTheme.typography.headlineLarge)
            Notices(page)
            Takeaway(page)
            Abstract(page.entry, short = false)
            Authors(page.entry)
            SecondAd(page)
        }
        scrolling(end.width(312.dp).padding(end = 22.dp)) { TryIt(page); FirstAd(page); ArxivCard(page); More(page) }
    } else scrolling(end.weight(1f).padding(horizontal = 20.dp)) {
        Notices(page)
        Takeaway(page)
        FirstAd(page)
        Abstract(page.entry, short = false)
        TryIt(page)
        ArxivCard(page)
        Byline(page.entry)
        Authors(page.entry)
        More(page)
        SecondAd(page)
    }
}

@Composable
private fun Modifier.sidePadding(): Modifier =
    windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))

/** The theme's colours running into each other, brighter in the upper corner. */
@Composable
private fun Modifier.heroBackground(): Modifier {
    val colors = MaterialTheme.colorScheme
    return background(colors.primaryContainer)
        .background(Brush.linearGradient(listOf(lerp(colors.primaryContainer, colors.primary, .26f), colors.primaryContainer.copy(alpha = 0f)), end = Offset(700f, 900f)))
        .background(Brush.linearGradient(listOf(colors.primaryContainer.copy(alpha = 0f), colors.tertiaryContainer.copy(alpha = .85f)), start = Offset(300f, 900f), end = Offset(Float.POSITIVE_INFINITY, 0f)))
}

// ---- Bar and buttons ----

@Composable
private fun PaperBar(page: PaperPage, collapsed: Boolean) {
    val colors = MaterialTheme.colorScheme
    Crossfade(collapsed, label = "Paper bar") { solid ->
        if (solid) Surface(color = colors.surfaceContainer) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().sidePadding().heightIn(min = 56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ReaderButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.common_back, onClick = page.onBack)
                Text(page.entry.title, Modifier.weight(1f).padding(horizontal = 6.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                SaveButton(page)
                ReaderButton(Icons.Filled.Share, R.string.reader_share, onClick = page.onShare)
            }
        } else PaperButtons(page, Modifier.statusBarsPadding().sidePadding().padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun PaperButtons(page: PaperPage, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth()) {
    val colors = MaterialTheme.colorScheme
    val plate = colors.surface.copy(alpha = .6f)
    GlassButtons(plate, colors.onSurface) { ReaderButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.common_back, onClick = page.onBack) }
    Spacer(Modifier.weight(1f))
    GlassButtons(plate, colors.onSurface) {
        SaveButton(page)
        ReaderButton(Icons.Filled.Share, R.string.reader_share, onClick = page.onShare)
    }
}

@Composable
private fun SaveButton(page: PaperPage) =
    if (page.saved) ReaderButton(Icons.Filled.Bookmark, R.string.reader_unsave, onClick = page.onSave)
    else ReaderButton(Icons.Outlined.BookmarkBorder, R.string.reader_save, onClick = page.onSave)

/** Side by side, or below each other when large letters need the whole width. */
@Composable
private fun Actions(page: PaperPage, modifier: Modifier) {
    if (LocalDensity.current.fontScale > 1.3f) Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReadButton(page, Modifier.fillMaxWidth())
        AskTinyButton(page.ask, R.string.reader_ask, Modifier.fillMaxWidth(), page.onAsk)
    } else Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ReadButton(page, Modifier.weight(1.45f))
        AskTinyButton(page.ask, R.string.reader_ask, Modifier.weight(1f), page.onAsk)
    }
}

@Composable
private fun ReadButton(page: PaperPage, modifier: Modifier) = Button(page.onRead, modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 14.dp)) {
    Icon(Icons.Outlined.PictureAsPdf, null, Modifier.size(18.dp))
    val at = page.position
    ButtonLabel(
        when {
            at == null -> stringResource(R.string.discover_pdf)
            at.finished -> stringResource(R.string.discover_pdf_finished)
            else -> stringResource(R.string.discover_pdf_continue, at.page + 1, at.pageCount)
        }
    )
}

// ---- Header ----

/** The paper as a sheet: its real first page, or its title and authors on an otherwise plain page until the PDF is here. */
@Composable
private fun PaperCover(page: PaperPage, width: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(width * .05f)
    Box(modifier.rotate(-4f).shadow(12.dp, shape).size(width, width * 1.3f).clip(shape).background(Color.White).clearAndSetSemantics { }) {
        val picture = page.cover ?: page.coverTop
        Crossfade(picture, label = "Cover") { image ->
            when (image) {
                null -> DrawnPage(page.entry, width)
                page.cover -> Image(remember(image) { image.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                else -> Column(Modifier.fillMaxSize()) {
                    Image(remember(image) { image.asImageBitmap() }, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                    PrintedLines(Modifier.fillMaxWidth().weight(1f).padding(horizontal = width * .12f, vertical = width * .05f))
                }
            }
        }
    }
}

@Composable
private fun DrawnPage(entry: DiscoverEntry, width: Dp) {
    // Printed on the sheet, so it grows with the sheet and not with the text size of the phone.
    val print = with(LocalDensity.current) { listOf(.072f, .036f).map { (width * it).toSp() } }
    val serif = TextStyle(color = Color(0xFF1C1B20), fontFamily = FontFamily.Serif, textAlign = TextAlign.Center, lineHeight = 1.2.em)
    Column(Modifier.fillMaxSize().padding(width * .08f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(width * .03f)) {
        Text(entry.title, style = serif.copy(fontSize = print[0], fontWeight = FontWeight.Bold), maxLines = 4, overflow = TextOverflow.Ellipsis)
        Text(entry.authors.split(", ").take(4).joinToString(" · "), style = serif.copy(fontSize = print[1], color = Color(0xFF77747F)), maxLines = 2, overflow = TextOverflow.Ellipsis)
        PrintedLines(Modifier.fillMaxWidth().weight(1f))
    }
}

/** Two columns of text, too small to read. */
@Composable
private fun PrintedLines(modifier: Modifier) = Canvas(modifier) {
    val step = size.width * .062f
    val column = size.width * .46f
    for (side in 0..1) for (line in 0 until (size.height / step).toInt()) {
        val short = line % 7 == 6
        if (line % 7 == 0 && line > 0) continue
        drawRoundRect(Color(0xFFCFCBD8), Offset(side * (size.width - column), line * step), Size(if (short) column * .6f else column, step * .36f), CornerRadius(step))
    }
}

@Composable
private fun PaperTitle(page: PaperPage, style: TextStyle, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (page.state.paperOfDay) Text(
        stringResource(R.string.reader_paper_of_day), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary
    )
    Text(page.entry.title, Modifier.semantics { heading() }, style = style, fontWeight = FontWeight.Black)
}

@Composable
private fun Byline(entry: DiscoverEntry) {
    val names = remember(entry.authors) { entry.authors.split(", ").filter(String::isNotBlank) }
    val first = names.firstOrNull() ?: entry.organization.takeIf(String::isNotBlank) ?: return
    val others = names.size - 1
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (names.isNotEmpty()) PeopleCircles(names, MaterialTheme.colorScheme.primaryContainer)
        Column(Modifier.weight(1f)) {
            Text(if (others > 0) pluralStringResource(R.plurals.reader_and_others, others, first, others) else first, style = MaterialTheme.typography.titleSmall)
            if (names.isNotEmpty() && entry.organization.isNotBlank()) Text(entry.organization, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Facts(page: PaperPage) {
    val entry = page.entry
    val format = remember { NumberFormat.getIntegerInstance() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        publicationDate(entry.date, LocalResources.current.configuration.locales[0])?.let { Fact(Icons.Outlined.CalendarMonth, it) }
        entry.upvotes?.let { Fact(Icons.Outlined.KeyboardArrowUp, format.format(it), pluralStringResource(R.plurals.discover_upvotes, it, it)) }
        entry.githubStars?.let { Fact(Icons.Outlined.StarOutline, format.format(it), pluralStringResource(R.plurals.discover_github_stars, it, it)) }
        page.position?.pageCount?.let { Fact(Icons.Outlined.Description, pluralStringResource(R.plurals.reader_pages, it, it)) }
        entry.comments?.takeIf { it > 0 }?.let { Fact(Icons.Outlined.ChatBubbleOutline, format.format(it), pluralStringResource(R.plurals.discover_comments, it, it)) }
    }
}

/** A short fact. [spoken] says in words what the icon means. */
@Composable
private fun Fact(icon: ImageVector, text: String, spoken: String = text) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.clearAndSetSemantics { contentDescription = spoken }, shape = CircleShape, color = colors.surface.copy(alpha = .62f), contentColor = colors.onSurface) {
        Row(Modifier.padding(horizontal = 11.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

// ---- Content ----

@Composable
private fun Notices(page: PaperPage) {
    if (!page.online) OfflineBanner(OfflineDetail.SAVED.message)
    else if (page.state.failed) DiscoverNotice(R.string.discover_detail_error, R.string.discover_retry, page.onRetry)
    if (page.state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun Takeaway(page: PaperPage) {
    val entry = page.entry
    if (entry.takeaway.isBlank()) return
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
        Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.discover_takeaway), Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(entry.takeaway, style = MaterialTheme.typography.titleMedium.copy(lineHeight = 1.5.em))
                    if (entry.takeawayModel.isNotBlank()) Text(stringResource(R.string.discover_generated_by, entry.takeawayModel), style = MaterialTheme.typography.labelSmall)
                }
                // Large text needs the room.
                val size = if (LocalDensity.current.fontScale > 1.3f) 64.dp else 96.dp
                Tiny(if (page.online) TinyMood.READING else TinyMood.SLEEPY, Modifier.align(Alignment.Bottom).size(size))
            }
        }
    }
}

@Composable
private fun Abstract(entry: DiscoverEntry, short: Boolean) {
    if (entry.summary.isBlank()) return
    var open by rememberSaveable(entry.id) { mutableStateOf(false) }
    var cut by remember(entry.id) { mutableStateOf(false) }
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReaderHeading(R.string.discover_abstract)
        Text(
            remember(entry.summary) { unwrapped(entry.summary) }, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 1.6.em), color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (short && !open) 7 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!open) cut = it.hasVisualOverflow }
        )
        if (short && (cut || open)) TextButton({ open = !open }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text(stringResource(if (open) R.string.reader_read_less else R.string.reader_read_all))
        }
        if (entry.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { entry.tags.take(5).forEach { Chip(it) } }
    }
}

@Composable
private fun Authors(entry: DiscoverEntry) {
    val authors = remember(entry.authors) { entry.authors.split(", ").filter(String::isNotBlank) }
    if (authors.size < 2) return
    var open by rememberSaveable(entry.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ReaderHeading(R.string.discover_authors)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (if (open) authors else authors.take(FEW_AUTHORS)).forEach { author ->
                Chip(author)
            }
        }
        val more = authors.size - FEW_AUTHORS
        if (more > 0) TextButton({ open = !open }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Text(if (open) stringResource(R.string.discover_fewer_authors) else pluralStringResource(R.plurals.discover_more_authors, more, more))
        }
    }
}

private const val FEW_AUTHORS = 8

@Composable
private fun Chip(text: String) = Text(
    text, Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge
)

/** Models, data, demos and code that belong to the paper. */
@Composable
private fun TryIt(page: PaperPage) {
    val state = page.state
    val colors = MaterialTheme.colorScheme
    val ready = state.models.filter(DiscoverFeeds::isRepoId)
    val linked = state.linkedModels.filter { it !in ready && DiscoverFeeds.isRepoId(it) }
    val total = ready.size + maxOf(state.totalModels - state.linkedModels.count(ready::contains), linked.size) + state.totalDatasets + state.totalSpaces +
        listOfNotNull(page.entry.githubRepo, page.entry.projectPage).size
    if (total == 0 && !state.modelsFailed) return
    val hub = "https://huggingface.co"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ReaderHeading(R.string.reader_try, total.takeIf { it > 0 })
        if (state.modelsFailed && page.online) DiscoverNotice(R.string.discover_models_error, R.string.discover_retry, page.onRetry)
        @Composable fun row(icon: ImageVector, plate: Color, ink: Color, title: String, kind: Int?, open: () -> Unit) =
            ReaderRow(icon, plate, ink, title, kind?.let { stringResource(it) }, page.online, open)
        val shownReady = ready.take(4)
        val shownLinked = linked.take(2)
        val datasets = state.datasets.filter(DiscoverFeeds::isRepoId).take(2)
        val spaces = state.spaces.filter(DiscoverFeeds::isRepoId).take(2)
        shownReady.forEach { row(Icons.Outlined.ViewInAr, colors.primaryContainer, colors.onPrimaryContainer, it, R.string.reader_kind_ready) { page.onModel(it) } }
        shownLinked.forEach { row(Icons.Outlined.ViewInAr, colors.surfaceContainerHighest, colors.onSurface, it, R.string.reader_kind_model) { page.onLink("$hub/$it") } }
        datasets.forEach { row(Icons.Outlined.Storage, colors.tertiaryContainer, colors.onTertiaryContainer, it, R.string.reader_kind_dataset) { page.onLink("$hub/datasets/$it") } }
        spaces.forEach { row(Icons.Outlined.AutoAwesome, colors.secondaryContainer, colors.onSecondaryContainer, it, R.string.reader_kind_space) { page.onLink("$hub/spaces/$it") } }
        page.entry.githubRepo?.let { url -> row(Icons.Outlined.Code, colors.surfaceContainerHighest, colors.onSurface, url.removePrefix("https://github.com/"), R.string.discover_github) { page.onLink(url) } }
        page.entry.projectPage?.let { url -> row(Icons.Outlined.Language, colors.surfaceContainerHighest, colors.onSurface, url.removePrefix("https://"), R.string.discover_project) { page.onLink(url) } }
        val shown = shownReady.size + shownLinked.size + datasets.size + spaces.size + listOfNotNull(page.entry.githubRepo, page.entry.projectPage).size
        if (total > shown) TextButton({ page.onLink(page.entry.url(DiscoverFeed.PAPERS)) }, enabled = page.online) { Text(stringResource(R.string.discover_original)) }
    }
}

@Composable
private fun ArxivCard(page: PaperPage) = OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("arXiv", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(page.entry.id, style = MaterialTheme.typography.titleSmall)
        }
        ReaderButton(Icons.Filled.ContentCopy, R.string.discover_copy_code, onClick = page.onCopyId)
        ReaderButton(Icons.AutoMirrored.Filled.OpenInNew, R.string.discover_arxiv, page.online) { page.onLink(page.entry.arxivUrl) }
    }
}

@Composable
private fun More(page: PaperPage) = MoreToRead(R.string.reader_more_papers, page.state.more, page.onPaper)

@Composable
private fun FirstAd(page: PaperPage) = NativeAdSlot(detailAds(DiscoverFeed.PAPERS).first, eligible = page.online, verticalSpacing = 0.dp)

@Composable
private fun SecondAd(page: PaperPage) = NativeAdSlot(detailAds(DiscoverFeed.PAPERS).second, eligible = page.online, verticalSpacing = 0.dp)

// ---- Previews ----

@Composable
private fun PaperSample(panes: ReaderPanes, mode: ThemeMode = ThemeMode.LIGHT, online: Boolean = true) = TinyModelsTheme(mode, AppTheme.DEFAULT, dynamicColor = false) {
    val entry = DiscoverEntry(
        "2512.04817", "Small Models, Steady Steps: Teaching Phones to Reason in Fewer Words", "2026-12-28",
        summary = "Small language models run well on phones, but long chains of reasoning make them slow and warm. We train a model to write a short plan before it answers, and to stop as soon as the plan is done. On eight tasks the answers become shorter and more often correct. The method needs no extra memory and works with models that people already have. All code and data are open.",
        authors = "Mina Okafor, Layla Haddad, Jonas Lindqvist, Ravi Iyer, Ana Duarte", organization = "Example Lab",
        takeaway = "A phone-size model learns to plan first and write later. It answers with fewer words and gets more of them right.", takeawayModel = "example/model",
        upvotes = 184, githubStars = 1200, githubRepo = "https://github.com/example/steady", tags = listOf("reasoning", "on-device")
    )
    val state = DiscoverDetailState(
        entry, paperOfDay = true, more = listOf(entry.copy(id = "1", title = "Thinking in Fewer Steps", upvotes = 96), entry.copy(id = "2", title = "Quiet Phones, Fast Answers", upvotes = 71)),
        models = listOf("example/steady-1b"), datasets = listOf("example/short-plans"), totalDatasets = 1, spaces = listOf("example/steady-demo"), totalSpaces = 1, loading = false
    )
    val page = PaperPage(entry, state, online, null, null, PdfReadingPosition(3, 12), true, AskState(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    Surface(color = MaterialTheme.colorScheme.surface) {
        when (panes) {
            ReaderPanes.PHONE, ReaderPanes.TABLET -> PaperColumn(page, panes == ReaderPanes.TABLET)
            else -> PaperPanes(page, panes == ReaderPanes.THREE)
        }
    }
}

@Preview(widthDp = 390, heightDp = 820) @Composable private fun PaperPhonePreview() = PaperSample(ReaderPanes.PHONE)
@Preview(widthDp = 360, heightDp = 820, locale = "de", fontScale = 1.4f) @Composable private fun PaperLargeTextPreview() = PaperSample(ReaderPanes.PHONE, ThemeMode.DARK, online = false)
@Preview(widthDp = 844, heightDp = 390) @Composable private fun PaperSidewaysPreview() = PaperSample(ReaderPanes.TWO)
@Preview(widthDp = 800, heightDp = 1160) @Composable private fun PaperTabletPreview() = PaperSample(ReaderPanes.TABLET)
@Preview(widthDp = 1240, heightDp = 780) @Composable private fun PaperTabletSidewaysPreview() = PaperSample(ReaderPanes.THREE)
