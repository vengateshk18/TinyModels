package com.ai.tinymodels.feature.models.screens

import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.runtime.derivedStateOf
import com.ai.tinymodels.feature.models.BrowseKind
import com.ai.tinymodels.feature.models.ImageBrowseContent
import com.ai.tinymodels.feature.models.ImageBrowseOptionsSheet
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.feedAdFollows
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.DownloadedTextModelsHeader
import com.ai.tinymodels.core.ui.components.DownloadedImportedBadge
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.feature.imagegen.DownloadedImageModelsSection
import com.ai.tinymodels.feature.imagegen.DownloadedImageModelsViewModel
import com.ai.tinymodels.core.ui.components.ErrorState
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip
import com.ai.tinymodels.core.ui.components.OfflineState
import com.ai.tinymodels.core.ui.components.PublisherLogo
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.core.ui.feed.FeedOptionsGroup
import com.ai.tinymodels.core.ui.feed.FeedOptionsSheet
import com.ai.tinymodels.core.ui.feed.FeedTopBar
import com.ai.tinymodels.core.ui.feed.FilterSortButton
import com.ai.tinymodels.data.collections.CollectionCatalog
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFeed
import com.ai.tinymodels.domain.model.ModelFilter
import com.ai.tinymodels.domain.model.ModelSummary
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.feature.models.DownloadedModelsViewModel
import com.ai.tinymodels.feature.models.LegacyImageDownloadsViewModel
import com.ai.tinymodels.feature.models.ModelListViewModel
import com.ai.tinymodels.feature.models.ModelsListOptions
import com.ai.tinymodels.feature.models.components.ActiveDownloadsSection
import com.ai.tinymodels.feature.models.components.ModelBrowseCard
import com.ai.tinymodels.feature.models.components.ModelImportDialog
import com.ai.tinymodels.feature.models.components.modelPublisher
import com.ai.tinymodels.feature.settings.SettingsGearButton
import kotlinx.coroutines.launch

internal enum class ModelsTab { BROWSE, DOWNLOADED }

/** What the Browse list shows below the Collections card. */
internal enum class BrowseView { LOADING, OFFLINE, ERROR, EMPTY, NO_MATCH, LIST }

/** What the Downloaded list shows. */
internal enum class DownloadedView { EMPTY, NO_MATCH, LIST }

/** One cell of a feed grid: an item, or the native ad that follows every few items. */
internal sealed interface FeedCell<out T> {
    data class Item<T>(val index: Int, val value: T) : FeedCell<T>
    data class Ad(val afterIndex: Int) : FeedCell<Nothing> {
        val key: String get() = "ad-$afterIndex"
    }
}

/** The Filter sheet's choices; nothing reaches the list until Apply. */
internal data class BrowseFilterDraft(val filter: ModelFilter = ModelFilter.ALL, val tag: String? = null) {
    fun withFilter(filter: ModelFilter) = copy(filter = filter)

    /** Tapping the selected tag again clears it. */
    fun withTag(tag: String?) = copy(tag = if (tag == this.tag) null else tag)

    fun reset() = BrowseFilterDraft()
}

/** A tab's own app bar search; closing it always clears the query. */
internal data class TabSearch(val open: Boolean = false, val query: String = "") {
    fun opened() = copy(open = true)
    fun typed(text: String) = copy(query = text)
    fun closed() = TabSearch()
}

private val TabSearchSaver = listSaver<TabSearch, Any>(
    save = { listOf(it.open, it.query) },
    restore = { TabSearch(open = it[0] as Boolean, query = it[1] as String) },
)

private enum class BrowseSheet { FILTER, SORT }

/** Small layout rules behind the Models tab, kept apart from Compose so they can be tested. */
internal object ModelsTabLayout {
    /** From this width (a phone in landscape, a foldable or a tablet) cards sit two to a row. */
    private val TwoColumnWidth = 600.dp
    private const val AD_INTERVAL = 4

    fun columns(width: Dp): Int = if (width >= TwoColumnWidth) 2 else 1

    fun browseView(loading: Boolean, offline: Boolean, failed: Boolean, models: Int, query: String): BrowseView = when {
        offline -> BrowseView.OFFLINE
        failed -> BrowseView.ERROR
        // A refresh keeps the current models on screen under a thin progress bar.
        models > 0 -> BrowseView.LIST
        loading -> BrowseView.LOADING
        query.isBlank() -> BrowseView.EMPTY
        else -> BrowseView.NO_MATCH
    }

    fun downloadedView(files: Int, matches: Int, downloads: Int, query: String): DownloadedView = when {
        files == 0 && downloads == 0 -> DownloadedView.EMPTY
        query.isNotBlank() && matches == 0 -> DownloadedView.NO_MATCH
        else -> DownloadedView.LIST
    }

    /** An ad gets its own full-width cell after every fourth item, so in two columns it falls between rows. */
    fun <T> feedCells(items: List<T>): List<FeedCell<T>> = buildList {
        items.forEachIndexed { index, item ->
            add(FeedCell.Item(index, item))
            if (feedAdFollows(index, AD_INTERVAL)) add(FeedCell.Ad(index))
        }
    }

    fun showCollections(searchOpen: Boolean, query: String): Boolean = !searchOpen && query.isBlank()

    /** Imported files have made-up ids, so only hub downloads get a publisher logo. */
    fun publisherOf(file: DownloadedModelFile): String? =
        if (file.isImported) null else modelPublisher(file.modelId)

    fun tagChoices(tagTypes: Map<String, List<String>>): List<String> = buildList {
        tagTypes["library"]?.let { addAll(it) }
        tagTypes["pipeline_tag"]?.let { addAll(it) }
        tagTypes["license"]?.let { licenses -> addAll(licenses.map { if (it.startsWith("license:")) it else "license:$it" }) }
        tagTypes["language"]?.take(10)?.let { addAll(it) }
        tagTypes["other"]?.take(10)?.let { addAll(it) }
    }.distinct().take(40)
}

private val ItemGap = 12.dp

/** Half the gap above and below each cell, so an ad slot with no ad leaves no extra space. */
private fun Modifier.feedCell(): Modifier = padding(vertical = ItemGap / 2)

/**
 * Models tab (bottom-nav). Two sub-tabs: Browse (Hugging Face catalog) and
 * Downloaded (on-device chat models). No back button — it's a root tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModelsTabScreen(
    selectedTab: ModelsTab,
    onTabSelected: (ModelsTab) -> Unit,
    onModelClick: (String) -> Unit,
    onOpenCollections: () -> Unit = {},
    onFileClick: (modelId: String, fileName: String) -> Unit = { _, _ -> },
    onOpenSettings: () -> Unit = {},
    onImageModelClick: ((String) -> Unit)? = null,
    onImageCatalogDetail: ((String) -> Unit)? = null,
    listViewModel: ModelListViewModel = hiltViewModel(),
    downloadedViewModel: DownloadedModelsViewModel = hiltViewModel()
) {
    val uiState by listViewModel.uiState.collectAsStateWithLifecycle()
    val localImage by listViewModel.browse.collectAsStateWithLifecycle()
    val hasImageBrowse = onImageCatalogDetail != null
    val kind = if (hasImageBrowse) localImage.kind else BrowseKind.CHAT
    val imageSide = kind == BrowseKind.IMAGE && selectedTab == ModelsTab.BROWSE
    val imageGrid = rememberLazyGridState()
    val importToast by listViewModel.importToast.collectAsStateWithLifecycle()
    val downloadedFiles by downloadedViewModel.downloadedFiles.collectAsStateWithLifecycle()
    val totalSizeBytes by downloadedViewModel.totalSizeBytes.collectAsStateWithLifecycle()
    val downloads by downloadedViewModel.downloads.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Browse keeps its search in the view model; Downloaded filters locally and saves its own.
    var downloadedSearch by rememberSaveable(stateSaver = TabSearchSaver) { mutableStateOf(TabSearch()) }
    var sheet by rememberSaveable { mutableStateOf<BrowseSheet?>(null) }
    val browseGrid = rememberLazyGridState()
    val downloadedGrid = rememberLazyGridState()
    val downloadedMatches = remember(downloadedFiles, downloadedSearch.query) {
        ModelsListOptions.searchDownloaded(downloadedFiles, downloadedSearch.query)
    }
    val imageViewModel = if (onImageModelClick != null) hiltViewModel<DownloadedImageModelsViewModel>() else null
    val imageModels = imageViewModel?.installed?.collectAsStateWithLifecycle()?.value
    val imageTransfers = imageViewModel?.transfers?.collectAsStateWithLifecycle()?.value.orEmpty()
    val browsing = selectedTab == ModelsTab.BROWSE

    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Best-effort: persistable permission not always available.
        }
        listViewModel.importModel(uri)
    }

    LaunchedEffect(importToast) {
        val message = importToast ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        listViewModel.consumeImportToast()
    }

    fun browseToTop() {
        scope.launch { (if (imageSide) imageGrid else browseGrid).scrollToItem(0) }
    }

    // Tab screen — outer Scaffold already handled the bottom nav-bar inset.
    // Only top + horizontal needed here.
    val safeTopHorizontal = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    Scaffold(
        contentWindowInsets = safeTopHorizontal,
        topBar = {
            FeedTopBar(
                title = stringResource(R.string.models_title),
                searching = if (imageSide) localImage.searchOpen else if (browsing) uiState.searchOpen else downloadedSearch.open,
                query = if (imageSide) localImage.query else if (browsing) uiState.searchQuery else downloadedSearch.query,
                onQueryChange = { text ->
                    if (imageSide) {
                        listViewModel.setImageSearch(true, text)
                        browseToTop()
                    } else if (browsing) {
                        listViewModel.search(text)
                        browseToTop()
                    } else {
                        downloadedSearch = downloadedSearch.typed(text)
                        scope.launch { downloadedGrid.scrollToItem(0) }
                    }
                },
                onOpenSearch = {
                    if (imageSide) listViewModel.setImageSearch(true, localImage.query)
                    else if (browsing) listViewModel.openSearch() else downloadedSearch = downloadedSearch.opened()
                },
                onCloseSearch = {
                    if (imageSide) listViewModel.setImageSearch(false, "")
                    else if (browsing) listViewModel.closeSearch() else downloadedSearch = downloadedSearch.closed()
                },
                searchPlaceholder = stringResource(
                    when {
                        imageSide -> R.string.models_image_search_placeholder
                        browsing -> R.string.models_search_placeholder
                        else -> R.string.downloaded_models_search_placeholder
                    }
                ),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
            ) {
                if (browsing) {
                    FilterSortButton(
                        filterChanged = if (imageSide) localImage.options.hasFilters else ModelsListOptions.filtered(uiState.selectedFilter, uiState.selectedTag),
                        sortChanged = if (imageSide) localImage.options.hasSort else ModelsListOptions.sorted(uiState.selectedFeed),
                        onFilter = { sheet = BrowseSheet.FILTER },
                        onSort = { sheet = BrowseSheet.SORT },
                    )
                }
                IconButton(
                    onClick = { modelPicker.launch(arrayOf("*/*")) },
                    enabled = !uiState.isImporting
                ) {
                    Icon(
                        Icons.Filled.FileUpload,
                        contentDescription = stringResource(R.string.settings_import_model)
                    )
                }
                SettingsGearButton(onOpenSettings)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                Tab(
                    selected = browsing,
                    onClick = { onTabSelected(ModelsTab.BROWSE) },
                    text = { Text(stringResource(R.string.models_browse_tab)) }
                )
                Tab(
                    selected = !browsing,
                    onClick = { onTabSelected(ModelsTab.DOWNLOADED) },
                    text = { Text(stringResource(R.string.models_downloaded_tab, downloadedFiles.size + imageModels.orEmpty().size)) }
                )
            }

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(tween(220, delayMillis = 60)) + slideInHorizontally(tween(280)) { direction * it / 12 }) togetherWith
                        (fadeOut(tween(140)) + slideOutHorizontally(tween(280)) { -direction * it / 12 })
                },
                label = "modelsTab",
                modifier = Modifier.fillMaxSize(),
            ) { tab ->
                when (tab) {
                    ModelsTab.BROWSE -> Column {
                        val activeGrid = if (kind == BrowseKind.IMAGE) imageGrid else browseGrid
                        val showSwitch by remember(activeGrid) {
                            derivedStateOf { !activeGrid.canScrollBackward || !activeGrid.lastScrolledForward }
                        }
                        AnimatedVisibility(visible = hasImageBrowse && showSwitch) {
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                                BrowseKind.entries.forEachIndexed { index, value ->
                                    SegmentedButton(
                                        selected = kind == value,
                                        onClick = { sheet = null; listViewModel.selectBrowseKind(value) },
                                        shape = SegmentedButtonDefaults.itemShape(index, BrowseKind.entries.size),
                                        icon = { Icon(if (value == BrowseKind.CHAT) Icons.Outlined.ChatBubbleOutline else Icons.Outlined.Image, null, Modifier.size(18.dp)) },
                                    ) {
                                        Text(stringResource(if (value == BrowseKind.CHAT) R.string.models_segment_chat else R.string.models_segment_image))
                                    }
                                }
                            }
                        }
                        AnimatedContent(
                            targetState = kind,
                            transitionSpec = {
                                val direction = if (targetState == BrowseKind.IMAGE) 1 else -1
                                (fadeIn() + slideInHorizontally { direction * it / 8 }) togetherWith
                                    (fadeOut() + slideOutHorizontally { -direction * it / 8 })
                            },
                            label = "browseKind",
                        ) { activeKind ->
                            if (activeKind == BrowseKind.IMAGE && onImageCatalogDetail != null) {
                                ImageBrowseContent(
                                    query = localImage.query, options = localImage.options,
                                    onModelDetails = onImageCatalogDetail, gridState = imageGrid,
                                )
                            } else BrowseContent(
                                uiState = uiState,
                                gridState = browseGrid,
                                onOpenCollections = onOpenCollections,
                                onModelClick = onModelClick,
                                onLoadMore = listViewModel::loadMore,
                                onRetry = listViewModel::refresh,
                            )
                        }
                    }
                    ModelsTab.DOWNLOADED -> DownloadedContent(
                        files = downloadedFiles,
                        matches = downloadedMatches,
                        query = downloadedSearch.query,
                        totalSizeBytes = totalSizeBytes,
                        downloads = downloads,
                        gridState = downloadedGrid,
                        onPauseDownload = downloadedViewModel::pauseDownload,
                        onResumeDownload = downloadedViewModel::resumeDownload,
                        onCancelDownload = downloadedViewModel::cancelDownload,
                        onFileClick = onFileClick,
                        imageModels = imageModels,
                        imageTransfers = imageTransfers,
                        imageLoadFailed = imageViewModel?.loadFailed == true,
                        onImageModelClick = onImageModelClick,
                    )
                }
            }
        }

        if (uiState.isImporting) {
            ModelImportDialog(progress = uiState.importProgress)
        }
    }

    if (imageSide && sheet != null) {
        ImageBrowseOptionsSheet(
            options = localImage.options, onDismiss = { sheet = null }, sortOnly = sheet == BrowseSheet.SORT,
            onApply = { listViewModel.setImageOptions(it); sheet = null; browseToTop() },
        )
    } else when (sheet) {
        BrowseSheet.FILTER -> BrowseFilterSheet(
            current = BrowseFilterDraft(uiState.selectedFilter, uiState.selectedTag),
            tags = remember(uiState.tagTypes) { ModelsTabLayout.tagChoices(uiState.tagTypes) },
            onDismiss = { sheet = null },
            onApply = { draft ->
                sheet = null
                listViewModel.applyBrowseOptions(uiState.selectedFeed, draft.filter, draft.tag)
                browseToTop()
            },
        )
        BrowseSheet.SORT -> BrowseSortSheet(
            current = uiState.selectedFeed,
            onDismiss = { sheet = null },
            onApply = { feed ->
                sheet = null
                listViewModel.applyBrowseOptions(feed, uiState.selectedFilter, uiState.selectedTag)
                browseToTop()
            },
        )
        null -> Unit
    }
}

// ---- Shared grid ----

/** One column on phones, two from [ModelsTabLayout.columns]'s breakpoint, always edge to edge. */
@Composable
private fun FeedGrid(state: LazyGridState, content: LazyGridScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(ModelsTabLayout.columns(maxWidth)),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 34.dp),
            horizontalArrangement = Arrangement.spacedBy(ItemGap),
            content = content,
        )
    }
}

private fun LazyGridScope.fullWidthItem(
    key: Any,
    contentType: Any? = null,
    content: @Composable LazyGridItemScope.() -> Unit,
) = item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = contentType, content = content)

// ---- Browse content ----

@Composable
private fun BrowseContent(
    uiState: ModelListViewModel.UiState,
    gridState: LazyGridState,
    onOpenCollections: () -> Unit,
    onModelClick: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val view = ModelsTabLayout.browseView(
        loading = uiState.isLoading,
        offline = uiState.isOfflineError,
        failed = uiState.error != null,
        models = uiState.models.size,
        query = uiState.searchQuery,
    )
    val cells = remember(uiState.models) { ModelsTabLayout.feedCells(uiState.models) }

    Box(Modifier.fillMaxSize()) {
        FeedGrid(gridState) {
            if (ModelsTabLayout.showCollections(uiState.searchOpen, uiState.searchQuery)) {
                fullWidthItem(key = "collections", contentType = "collections") {
                    CollectionsEntryCard(
                        onClick = onOpenCollections,
                        modifier = Modifier.animateItem().feedCell()
                    )
                }
            }
            when (view) {
                BrowseView.LOADING -> fullWidthItem(key = "state-loading", contentType = "state") {
                    FeedMessage(
                        animation = FeedAnimation.SEARCHING,
                        title = stringResource(R.string.models_loading_title),
                        modifier = Modifier.animateItem()
                    )
                }
                BrowseView.OFFLINE -> fullWidthItem(key = "state-offline", contentType = "state") {
                    OfflineState(onRetry = onRetry, modifier = Modifier.animateItem())
                }
                BrowseView.ERROR -> fullWidthItem(key = "state-error", contentType = "state") {
                    ErrorState(
                        message = uiState.errorMessageRes?.let { stringResource(it) }
                            ?: stringResource(R.string.models_error_failed_to_load),
                        onRetry = onRetry,
                        modifier = Modifier.animateItem()
                    )
                }
                BrowseView.EMPTY -> fullWidthItem(key = "state-empty", contentType = "state") {
                    FeedMessage(
                        animation = FeedAnimation.EMPTY,
                        title = stringResource(R.string.models_empty_title),
                        message = stringResource(R.string.models_empty_message),
                        modifier = Modifier.animateItem()
                    )
                }
                BrowseView.NO_MATCH -> fullWidthItem(key = "state-no-match", contentType = "state") {
                    FeedMessage(
                        animation = FeedAnimation.EMPTY,
                        title = stringResource(R.string.models_no_match_title, uiState.searchQuery.trim()),
                        message = stringResource(R.string.models_empty_message),
                        modifier = Modifier.animateItem()
                    )
                }
                BrowseView.LIST -> {
                    modelCells(cells, onModelClick)
                }
            }
            if ((uiState.hasMore || uiState.isLoadingMore) && view in setOf(BrowseView.LIST, BrowseView.EMPTY, BrowseView.NO_MATCH)) {
                fullWidthItem(key = "load-more", contentType = "load-more") {
                    LoadMoreFooter(loading = uiState.isLoadingMore, onLoadMore = onLoadMore, modifier = Modifier.animateItem())
                }
            }
        }

        // A search or filter change keeps the old results visible under this bar until the new ones land.
        AnimatedVisibility(
            visible = uiState.isLoading && view == BrowseView.LIST,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
        ) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

private fun LazyGridScope.modelCells(cells: List<FeedCell<ModelSummary>>, onModelClick: (String) -> Unit) {
    items(
        items = cells,
        key = { cell ->
            when (cell) {
                is FeedCell.Item -> "model:${cell.value.modelId}"
                is FeedCell.Ad -> cell.key
            }
        },
        span = { cell -> if (cell is FeedCell.Ad) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
        contentType = { cell -> if (cell is FeedCell.Ad) "ad" else "model" },
    ) { cell ->
        when (cell) {
            is FeedCell.Item -> ModelBrowseCard(
                model = cell.value,
                onClick = { onModelClick(cell.value.modelId) },
                modifier = Modifier.animateItem().feedCell()
            )
            is FeedCell.Ad -> Box(Modifier.animateItem()) {
                NativeAdSlot(AdPlacement.ModelsList, verticalSpacing = ItemGap)
            }
        }
    }
}

@Composable
private fun LoadMoreFooter(loading: Boolean, onLoadMore: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(targetState = loading, label = "loadMore") { busy ->
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
            } else {
                FilledTonalButton(onClick = onLoadMore) {
                    Text(stringResource(R.string.models_load_more))
                }
            }
        }
    }
}

/**
 * Leads to the Collections screen: a few overlapping publisher logos, a title and a
 * subtitle on a softly moving tonal background, in the style of the Image Studio card.
 */
@Composable
private fun CollectionsEntryCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val owners = remember { CollectionCatalog.owners(0) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, label = "collectionsPress")
    // Read only in draw and graphics layers, so the card never recomposes per frame.
    val drift by rememberInfiniteTransition(label = "collectionsCard").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(7_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "collectionsDrift",
    )
    val container = colors.secondaryContainer
    val glow = colors.primaryContainer
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(22.dp),
        color = container,
        contentColor = colors.onSecondaryContainer,
        interactionSource = interaction,
    ) {
        Row(
            Modifier
                .drawBehind {
                    drawRect(
                        Brush.linearGradient(
                            listOf(container, glow, container),
                            start = Offset(size.width * (drift - .6f), 0f),
                            end = Offset(size.width * (drift + .6f), size.height),
                        )
                    )
                }
                .padding(horizontal = 15.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                owners.forEach { owner ->
                    PublisherLogo(
                        publisher = owner,
                        fallbackLetter = owner,
                        size = 30.dp,
                        shape = CircleShape,
                        modifier = Modifier.border(2.dp, container, CircleShape)
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(R.string.models_collections_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(R.string.models_collections_entry_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

// ---- Filter and sort sheets ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrowseFilterSheet(
    current: BrowseFilterDraft,
    tags: List<String>,
    onDismiss: () -> Unit,
    onApply: (BrowseFilterDraft) -> Unit,
) {
    var draft by remember(current) { mutableStateOf(current) }
    FeedOptionsSheet(
        title = stringResource(R.string.models_filters_title),
        onDismiss = onDismiss,
        onReset = { draft = draft.reset() },
        onApply = { onApply(draft) },
    ) {
        FeedOptionsGroup(stringResource(R.string.models_filter_format)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModelFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = draft.filter == filter,
                        onClick = { draft = draft.withFilter(filter) },
                        label = { Text(stringResource(filter.labelRes)) }
                    )
                }
            }
        }
        if (tags.isNotEmpty()) {
            FeedOptionsGroup(stringResource(R.string.models_tag_filter_label)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = draft.tag == null,
                        onClick = { draft = draft.withTag(null) },
                        label = { Text(stringResource(R.string.models_tag_filter_any)) }
                    )
                    tags.forEach { tag ->
                        FilterChip(
                            selected = draft.tag == tag,
                            onClick = { draft = draft.withTag(tag) },
                            label = {
                                Text(tag.removePrefix("license:"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseSortSheet(
    current: ModelFeed,
    onDismiss: () -> Unit,
    onApply: (ModelFeed) -> Unit,
) {
    var draft by remember(current) { mutableStateOf(current) }
    FeedOptionsSheet(
        title = stringResource(R.string.models_filter_feed),
        onDismiss = onDismiss,
        onReset = { draft = ModelFeed.POPULAR },
        onApply = { onApply(draft) },
    ) {
        Column(Modifier.selectableGroup()) {
            ModelFeed.entries.forEach { feed ->
                val selected = draft == feed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .selectable(selected = selected, onClick = { draft = feed }, role = Role.RadioButton)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Text(stringResource(feed.labelRes), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

// ---- Downloaded content: individual text files and installed image models ----

@Composable
private fun DownloadedContent(
    files: List<DownloadedModelFile>,
    matches: List<DownloadedModelFile>,
    query: String,
    totalSizeBytes: Long,
    downloads: List<ActiveDownload>,
    gridState: LazyGridState,
    onPauseDownload: (ActiveDownload) -> Unit,
    onResumeDownload: (ActiveDownload) -> Unit,
    onCancelDownload: (ActiveDownload) -> Unit,
    onFileClick: (modelId: String, fileName: String) -> Unit,
    imageModels: List<ImageModel>?,
    imageTransfers: List<Pair<ImageModelManifest, ImageModelDownloadStatus>>,
    imageLoadFailed: Boolean,
    onImageModelClick: ((String) -> Unit)?,
    legacyViewModel: LegacyImageDownloadsViewModel = hiltViewModel(),
) {
    val legacy by legacyViewModel.files.collectAsStateWithLifecycle()
    val legacyKeys = remember(legacy) { legacy.mapTo(mutableSetOf()) { it.row.modelId to it.row.fileName } }
    val legacyMatches = remember(legacy, query) { legacy.filter { it.matchesQuery(query) } }
    val textMatches = remember(matches, legacyKeys) { matches.filterNot { (it.modelId to it.fileName) in legacyKeys } }
    val textFiles = remember(files, legacyKeys) { files.filterNot { (it.modelId to it.fileName) in legacyKeys } }
    val textBytes = if (legacyKeys.isEmpty()) totalSizeBytes else textFiles.sumOf { it.sizeBytes }
    val searching = query.isNotBlank()
    val resources = LocalContext.current.resources
    val imageMatches = imageModels?.filter { model ->
        val key = query.trim()
        key.isEmpty() || model.id.contains(key, ignoreCase = true) ||
            resources.getString(model.manifest.displayNameRes).contains(key, ignoreCase = true) ||
            model.manifest.files.any { it.name.contains(key, ignoreCase = true) }
    }
    val showImages = onImageModelClick != null && (!searching || imageMatches.orEmpty().isNotEmpty())
    val view = ModelsTabLayout.downloadedView(
        files = files.size + imageModels.orEmpty().size + if (showImages && !searching) 1 else 0,
        matches = textMatches.size + imageMatches.orEmpty().size + legacyMatches.size,
        downloads = downloads.size,
        query = query,
    )
    val cells = remember(textMatches) { ModelsTabLayout.feedCells(textMatches) }

    FeedGrid(gridState) {
        when (view) {
            DownloadedView.EMPTY -> fullWidthItem(key = "downloaded-empty", contentType = "state") {
                FeedMessage(
                    animation = FeedAnimation.EMPTY,
                    title = stringResource(R.string.downloaded_models_empty_title),
                    message = stringResource(R.string.downloaded_models_empty_message),
                    modifier = Modifier.animateItem()
                )
            }
            DownloadedView.NO_MATCH -> fullWidthItem(key = "downloaded-no-match", contentType = "state") {
                FeedMessage(
                    animation = FeedAnimation.EMPTY,
                    title = stringResource(R.string.downloaded_models_no_match_title, query.trim()),
                    message = stringResource(R.string.downloaded_models_no_match_message),
                    modifier = Modifier.animateItem()
                )
            }
            DownloadedView.LIST -> {
                if (showImages && onImageModelClick != null) {
                    fullWidthItem(key = "downloaded-image-models", contentType = "images") {
                        Box(Modifier.animateItem().feedCell()) {
                            DownloadedImageModelsSection(
                                installed = imageMatches,
                                transfers = if (searching) emptyList() else imageTransfers,
                                loadFailed = imageLoadFailed,
                                onManage = null,
                                onImageModelClick = onImageModelClick,
                            )
                        }
                    }
                }
                if (legacyMatches.isNotEmpty()) {
                    fullWidthItem(key = "legacy-image-downloads", contentType = "images") {
                        LegacyImageDownloads(legacyMatches, legacyViewModel, Modifier.animateItem().feedCell())
                    }
                }
                if (!searching && downloads.isNotEmpty()) {
                    fullWidthItem(key = "active-downloads", contentType = "downloads") {
                        ActiveDownloadsSection(
                            downloads = downloads,
                            onPause = onPauseDownload,
                            onResume = onResumeDownload,
                            onCancel = onCancelDownload,
                            modifier = Modifier.animateItem().feedCell()
                        )
                    }
                }
                if (!searching && textFiles.isNotEmpty()) {
                    fullWidthItem(key = "text-models-header", contentType = "header") {
                        DownloadedTextModelsHeader(Modifier.animateItem())
                    }
                    fullWidthItem(key = "downloaded-summary", contentType = "summary") {
                        DownloadedSummaryCard(
                            fileCount = textFiles.size,
                            totalSizeBytes = textBytes,
                            modifier = Modifier.animateItem().feedCell()
                        )
                    }
                }
                items(
                    items = cells,
                    key = { cell ->
                        when (cell) {
                            is FeedCell.Item -> "file:${cell.value.modelId}/${cell.value.fileName}"
                            is FeedCell.Ad -> cell.key
                        }
                    },
                    span = { cell -> if (cell is FeedCell.Ad) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                    contentType = { cell -> if (cell is FeedCell.Ad) "ad" else "file" },
                ) { cell ->
                    when (cell) {
                        is FeedCell.Item -> DownloadedFileCard(
                            file = cell.value,
                            onClick = { onFileClick(cell.value.modelId, cell.value.fileName) },
                            modifier = Modifier.animateItem().feedCell()
                        )
                        is FeedCell.Ad -> Box(Modifier.animateItem()) {
                            NativeAdSlot(AdPlacement.DownloadedModelsList, verticalSpacing = ItemGap)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadedSummaryCard(fileCount: Int, totalSizeBytes: Long, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    pluralStringResource(R.plurals.models_file_count, fileCount, fileCount),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    Formatters.formatBytes(totalSizeBytes, LocalContext.current.resources),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Icon(
                Icons.Filled.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadedFileCard(
    file: DownloadedModelFile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val publisher = remember(file.modelId, file.isImported) { ModelsTabLayout.publisherOf(file) }
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (publisher != null) {
                PublisherLogo(
                    publisher = publisher,
                    fallbackLetter = file.modelId.substringAfterLast('/'),
                    size = 40.dp,
                    shape = RoundedCornerShape(12.dp)
                )
            } else {
                // Imported files have no publisher; a file tile keeps the rows aligned.
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    file.fileName.substringAfterLast("/"),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    file.modelId,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModelKindChip(ModelKind.TEXT)
                    if (file.isImported) DownloadedImportedBadge()
                    Text(
                        Formatters.formatBytes(file.sizeBytes, LocalContext.current.resources),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
