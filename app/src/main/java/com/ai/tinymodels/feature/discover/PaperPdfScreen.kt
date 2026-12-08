package com.ai.tinymodels.feature.discover

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(title ?: "arXiv ${viewModel.id}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    if (pdf != null) {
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
                    IconButton(enabled = !fileActionPending, onClick = onBack) {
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
                            Text(
                                stringResource(
                                    if (online) R.string.discover_pdf_error else R.string.discover_offline_empty
                                ),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                            if (online) {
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
    modifier: Modifier
) {
    val pages = rememberLazyListState(initialFirstVisibleItemIndex = pdf.lastPage)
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
            .collect(viewModel::recordPage)
    }
    val dimColorFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(.58f, .58f, .58f, 1f) })
    }

    Column(modifier) {
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth()
                .background(if (dimmed) Color(0xFF202020) else MaterialTheme.colorScheme.surface)
                .transformable(state = zoomState, canPan = { false }, lockRotationOnZoomPan = true),
            contentAlignment = Alignment.TopCenter
        ) {
            val pageWidth = minOf(maxWidth, 840.dp)
            Box(Modifier.fillMaxHeight().horizontalScroll(horizontalScroll)) {
                LazyColumn(
                    modifier = Modifier.width(pageWidth * zoom).fillMaxHeight(),
                    state = pages,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    items(pdf.pageCount) { page ->
                        PdfPage(pdf, page, viewModel, dimColorFilter.takeIf { dimmed })
                    }
                }
            }
        }
        Surface(tonalElevation = 2.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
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
                    Text(pageLabel, style = MaterialTheme.typography.labelLarge)
                    if (pdf.pageCount > 1) {
                        val jumpLabel = stringResource(R.string.discover_pdf_page_jump)
                        Slider(
                            value = shownPage.toFloat(),
                            valueRange = 0f..(pdf.pageCount - 1).toFloat(),
                            onValueChange = { value -> pagePreview = pdfPageIndex(value, pdf.pageCount) },
                            onValueChangeFinished = {
                                pagePreview?.let { target ->
                                    pages.requestScrollToItem(target)
                                    viewModel.recordPage(target)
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
private fun PdfPage(pdf: PaperPdf, page: Int, viewModel: PaperPdfViewModel, colorFilter: ColorFilter?) {
    var retry by remember { mutableIntStateOf(0) }
    val result by produceState<Result<Bitmap>?>(null, pdf, page, retry) {
        value = null
        value = loadPdf { viewModel.page(pdf, page) }
    }
    val bitmap = result?.getOrNull()
    if (bitmap != null) {
        Image(
            remember(bitmap) { bitmap.asImageBitmap() },
            stringResource(R.string.discover_pdf_page, page + 1),
            Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height),
            colorFilter = colorFilter
        )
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
