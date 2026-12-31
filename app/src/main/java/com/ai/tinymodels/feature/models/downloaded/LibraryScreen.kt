package com.ai.tinymodels.feature.models.downloaded

import com.ai.tinymodels.core.ads.listAdFollows
import com.ai.tinymodels.core.ads.TopAd
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Expand
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.feature.models.DownloadedModelsViewModel
import com.ai.tinymodels.feature.models.LegacyImageDownloadsViewModel
import com.ai.tinymodels.feature.models.components.DownloadCancelDialog
import com.ai.tinymodels.feature.models.screens.LegacyImageDownloads
import kotlinx.coroutines.launch

/** Where the list leads. Opening a model shows its page; using it starts from there. */
internal class LibraryActions(
    val onText: (modelId: String, fileName: String) -> Unit,
    val onPicture: (id: String) -> Unit,
    val onEssential: (Essential) -> Unit,
    val onBrowse: () -> Unit,
    val onBrowsePictures: () -> Unit,
    val onSearchBrowse: ((String) -> Unit)?,
    val onImport: (() -> Unit)?,
    /** The page a model was downloaded from, for a missing part. */
    val onModelPage: (modelId: String) -> Unit,
    /** Shows a model beside the list on wide screens. [onClose] is for when it was deleted. */
    val pane: @Composable (LibrarySelection, onClose: () -> Unit) -> Unit,
)

private val Gap = 12.dp

/** Half the gap above and below each cell, so an ad slot without an ad leaves nothing behind. */
private fun Modifier.cell() = padding(vertical = Gap / 2)

@Composable
internal fun DownloadedLibraryContent(
    query: String, actions: LibraryActions, viewModel: DownloadedModelsViewModel, gridState: LazyGridState, modifier: Modifier = Modifier,
    legacyViewModel: LegacyImageDownloadsViewModel = hiltViewModel(),
) {
    val all by viewModel.library.collectAsStateWithLifecycle()
    val failed by viewModel.libraryFailed.collectAsStateWithLifecycle()
    val problem by viewModel.downloadProblem.collectAsStateWithLifecycle()
    val legacy by legacyViewModel.files.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.RECENT) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var dropping by remember { mutableStateOf<Transfer?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val problemText = stringResource(R.string.library_problem)
    LaunchedEffect(problem) {
        if (problem) { Toast.makeText(context, problemText, Toast.LENGTH_LONG).show(); viewModel.problemShown() }
    }

    val library = remember(all, legacy) { all?.withoutFiles(legacy.mapTo(mutableSetOf()) { it.row.modelId to it.row.fileName }) }
    val view = remember(library, filter, sort, query) { library?.view(filter, sort, query) }
    val oldPictures = remember(legacy, query, filter) {
        if (filter == LibraryFilter.ALL || filter == LibraryFilter.IMAGE) legacy.filter { it.matchesQuery(query) } else emptyList()
    }
    val largestFirst = { sort = LibrarySort.LARGEST; scope.launch { gridState.scrollToItem(0) }; Unit }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = libraryLayout(maxWidth.value, maxHeight.value)
        val panes = layout == LibraryLayout.PANES
        val columns = if (layout == LibraryLayout.GRID) 2 else 1
        when {
            failed && library == null -> Message(
                TinyMood.WORRIED, stringResource(R.string.library_load_failed), stringResource(R.string.library_load_failed_message)
            ) { MessageButton(Icons.Filled.Refresh, stringResource(R.string.common_retry), true, viewModel::readAgain) }
            library == null || view == null -> Loading(columns)
            view.state == LibraryState.EMPTY && oldPictures.isEmpty() && filter != LibraryFilter.ESSENTIAL -> Message(
                TinyMood.CURIOUS, stringResource(R.string.downloaded_models_empty_title), stringResource(R.string.library_empty_message),
                beside = layout == LibraryLayout.SIDE
            ) {
                MessageButton(Icons.Filled.Download, stringResource(R.string.library_browse), true, actions.onBrowse)
                actions.onImport?.let { MessageButton(Icons.Filled.FileUpload, stringResource(R.string.library_import_file), false, it) }
                // Voices, search and the picture check work without any other model.
                TextButton({ filter = LibraryFilter.ESSENTIAL }) { Text(stringResource(R.string.library_group_essentials)) }
            }
            else -> {
                fun show(key: String, away: () -> Unit) { if (panes) open = key else away() }
                val list: @Composable (Modifier, Boolean) -> Unit = { listModifier, header ->
                    LazyVerticalGrid(
                        GridCells.Fixed(columns), listModifier, gridState,
                        PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp - Gap / 2, bottom = 34.dp),
                        horizontalArrangement = Arrangement.spacedBy(Gap)
                    ) {
                        wide("top-ad") { TopAd(AdPlacement.ManageModels) }
                        if (header) {
                            if (!panes && query.isBlank()) wide("storage") { StorageCard(library, columns > 1, view.transfers.isNotEmpty(), filter, largestFirst, Modifier.animateItem()) }
                            if (query.isBlank()) wide("filters") {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChips(library, filter, { filter = it }, Modifier.weight(1f))
                                    if (columns > 1) SortButton(sort, { sort = it }, layout)
                                }
                            }
                        }
                        libraryItems(
                            view, columns, query.isNotBlank(), oldPictures.isNotEmpty(),
                            sortButton = if (columns == 1) { { SortButton(sort, { sort = it }, layout) } } else null,
                            transfer = { item, m ->
                                TransferCard(item, { viewModel.pause(item) }, { viewModel.resume(item) }, { dropping = item }, largestFirst, m)
                            },
                            text = { item, m ->
                                TextModelCard(item, panes && open == item.key, { show(item.key) { actions.onText(item.file.modelId, item.file.fileName) } }, { actions.onModelPage(item.file.modelId) }, m)
                            },
                            picture = { item, m ->
                                PictureModelCard(item, panes && open == item.key, { show(item.key) { actions.onPicture(item.model.id) } }, m)
                            },
                            essential = { item, m ->
                                EssentialCard(item, panes && open == item.transferKey, { show(item.transferKey) { actions.onEssential(item.which) } }, { viewModel.download(item.which) }, m)
                            },
                            old = { LegacyImageDownloads(oldPictures, legacyViewModel, it) }
                        )
                        if (oldPictures.isEmpty()) when (view.state) {
                            LibraryState.NO_MATCH -> wide("no-match") {
                                Message(TinyMood.CONFUSED, stringResource(R.string.downloaded_models_no_match_title, query.trim()), stringResource(R.string.downloaded_models_no_match_message), fill = false) {
                                    actions.onSearchBrowse?.let { MessageButton(Icons.Filled.Search, stringResource(R.string.library_search_browse), true) { it(query.trim()) } }
                                }
                            }
                            LibraryState.EMPTY_GROUP -> wide("no-group") {
                                if (filter == LibraryFilter.IMAGE) Message(TinyMood.PAINTING, stringResource(R.string.library_no_image), stringResource(R.string.library_no_image_message), fill = false) {
                                    MessageButton(Icons.Filled.Download, stringResource(R.string.library_find_image), true, actions.onBrowsePictures)
                                } else Message(TinyMood.CURIOUS, stringResource(R.string.library_no_text), stringResource(R.string.library_empty_message), fill = false) {
                                    MessageButton(Icons.Filled.Download, stringResource(R.string.library_browse), true, actions.onBrowse)
                                }
                            }
                            else -> Unit
                        }
                    }
                }
                when (layout) {
                    LibraryLayout.SIDE -> Row {
                        Column(
                            Modifier.width(268.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 12.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SmallStorageCard(library, view.transfers.isNotEmpty(), filter)
                            FilterRows(library, filter) { filter = it }
                        }
                        list(Modifier.weight(1f), false)
                    }
                    LibraryLayout.PANES -> Row {
                        BackHandler(open != null) { open = null }
                        list(Modifier.width(420.dp), true)
                        // A model that was deleted elsewhere has nothing to show any more.
                        val shown = remember(library, open) { library.selection(open) }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            if (shown != null) actions.pane(shown) { open = null }
                            else StoragePane(library, view.transfers.isNotEmpty(), filter, largestFirst) { open = it }
                        }
                    }
                    else -> list(Modifier.fillMaxSize(), true)
                }
            }
        }
    }

    dropping?.let { transfer ->
        DownloadCancelDialog({ dropping = null }) { dropping = null; viewModel.drop(transfer) }
    }
}

private fun LazyGridScope.wide(key: String, content: @Composable androidx.compose.foundation.lazy.grid.LazyGridItemScope.() -> Unit) =
    item(key, { GridItemSpan(maxLineSpan) }, key) { Box(Modifier.cell()) { content() } }

/** The groups in a fixed order: what is loading, chat models, picture models, helpers. */
private fun LazyGridScope.libraryItems(
    view: LibraryView, columns: Int, searching: Boolean, hasOld: Boolean, sortButton: (@Composable () -> Unit)?,
    transfer: @Composable (Transfer, Modifier) -> Unit, text: @Composable (TextModel, Modifier) -> Unit,
    picture: @Composable (PictureModel, Modifier) -> Unit, essential: @Composable (EssentialModel, Modifier) -> Unit, old: @Composable (Modifier) -> Unit
) {
    // The button stands beside the first group it changes.
    val sortText = view.texts.isNotEmpty()
    if (view.transfers.isNotEmpty()) {
        wide("transfers") {
            val speed = view.transfers.filter { it.phase == TransferPhase.RUNNING }.sumOf { it.bytesPerSecond }
            GroupTitle(stringResource(R.string.library_downloading), listOfNotNull(
                "${view.transfers.size}", if (speed > 0) stringResource(R.string.downloads_speed_only, Formatters.formatBytes(speed, LocalResources.current)) else null
            ).joinToString(" · "))
        }
        group(view.transfers, columns, { "loading:" + it.key }, "transfer", ads = false, transfer)
    }
    if (view.texts.isNotEmpty()) {
        if (!searching) wide("texts") { GroupTitle(stringResource(R.string.library_group_text), sizeOf(view.texts), sortButton) }
        group(view.texts, columns, { it.key }, "text", ads = true, text)
    }
    if (view.pictures.isNotEmpty() || hasOld) {
        if (!searching) wide("pictures") { GroupTitle(stringResource(R.string.image_entry_models), sizeOf(view.pictures), sortButton.takeUnless { sortText }) }
        group(view.pictures, columns, { it.key }, "picture", ads = true, picture)
        if (hasOld) wide("old-pictures") { old(Modifier.animateItem()) }
    }
    if (view.essentials.isNotEmpty()) {
        wide("essentials") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val here = view.essentials.filter { it.ready }
                GroupTitle(stringResource(R.string.library_group_essentials), "${here.size}" + if (here.isEmpty()) "" else " · " + Formatters.formatBytes(here.sumOf { it.which.bytes }, LocalResources.current))
                Text(stringResource(R.string.library_essentials_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        group(view.essentials, columns, { it.transferKey }, "essential", ads = false, essential)
        wide("essentials-hint") {
            Text(stringResource(R.string.library_essentials_delete_hint), Modifier.fillMaxWidth().padding(horizontal = 12.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun sizeOf(models: List<LibraryModel>) = "${models.size} · " + Formatters.formatBytes(models.sumOf { it.bytes }, LocalResources.current)

private fun <T> LazyGridScope.group(items: List<T>, columns: Int, key: (T) -> String, type: String, ads: Boolean, card: @Composable (T, Modifier) -> Unit) {
    items.forEachIndexed { index, item ->
        item(key(item), { GridItemSpan(if (takesWholeRow(index, items.size, columns)) maxLineSpan else 1) }, type) { card(item, Modifier.animateItem().cell()) }
        // An ad stands between full rows.
        if (ads && listAdFollows(index)) item("ad-$type-$index", { GridItemSpan(maxLineSpan) }, "ad") {
            NativeAdSlot(AdPlacement.DownloadedModelsList, verticalSpacing = Gap)
        }
    }
}

@Composable
private fun GroupTitle(title: String, detail: String, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

// ---- storage ----

private fun storageMood(filter: LibraryFilter, loading: Boolean, full: Boolean) = when {
    full -> TinyMood.WORRIED
    loading -> TinyMood.CHEER
    filter == LibraryFilter.IMAGE -> TinyMood.PAINTING
    else -> TinyMood.HAPPY
}

/** Colours of the groups in the bar. They are the same as on the cards. */
@Composable
private fun parts(storage: LibraryStorage): List<Triple<String, Long, Color>> = with(MaterialTheme.colorScheme) {
    listOf(
        Triple(stringResource(R.string.library_text), storage.text, primary), Triple(stringResource(R.string.library_image), storage.image, tertiary),
        Triple(stringResource(R.string.library_essentials), storage.essential, secondary), Triple(stringResource(R.string.library_unfinished), storage.unfinished, outline)
    ).filter { it.second > 0 }
}

@Composable
private fun StorageBar(storage: LibraryStorage) {
    val parts = parts(storage)
    val whole = (storage.used + storage.free).coerceAtLeast(1).toFloat()
    Row(
        Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = .65f)).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Never thinner than can be seen; the numbers below say how much it is.
        parts.forEach { (_, bytes, color) -> Box(Modifier.weight((bytes / whole).coerceAtLeast(.012f)).fillMaxHeight().background(color)) }
        val free = storage.free / whole
        if (free > 0) Spacer(Modifier.weight(free))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageLegend(storage: LibraryStorage) {
    val resources = LocalResources.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        parts(storage).forEach { (name, bytes, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(9.dp).background(color, CircleShape))
                Text(name, style = MaterialTheme.typography.bodySmall)
                Text(Formatters.formatBytes(bytes, resources), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StorageSurface(full: Boolean, modifier: Modifier, inside: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill = if (full) colors.errorContainer else colors.primaryContainer
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(26.dp), Color.Transparent, if (full) colors.onErrorContainer else colors.onPrimaryContainer) {
        Column(Modifier.background(Brush.linearGradient(listOf(fill, fill.copy(alpha = .6f).compositeOver(colors.surface)))).padding(inside),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun StorageWords(library: DownloadedLibrary, modifier: Modifier = Modifier) {
    val storage = library.storage
    val resources = LocalResources.current
    val count = library.count(LibraryFilter.ALL)
    Column(modifier) {
        Text(stringResource(if (storage.almostFull) R.string.library_almost_full else R.string.library_on_device), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(if (storage.almostFull) stringResource(R.string.library_left, Formatters.formatBytes(storage.free, resources)) else Formatters.formatBytes(storage.used, resources),
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text(
            if (storage.almostFull) stringResource(R.string.library_used_total, Formatters.formatBytes(storage.used, resources))
            else stringResource(R.string.library_free, Formatters.formatBytes(storage.free, resources)) + " · " + pluralStringResource(R.plurals.library_models, count, count),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun StorageCard(library: DownloadedLibrary, wide: Boolean, loading: Boolean, filter: LibraryFilter, onLargest: () -> Unit, modifier: Modifier = Modifier) {
    val storage = library.storage
    val mood = storageMood(filter, loading, storage.almostFull)
    StorageSurface(storage.almostFull, modifier) {
        if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            StorageWords(library)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { StorageBar(storage); StorageLegend(storage) }
            Tiny(mood, Modifier.size(104.dp))
        } else {
            // Tiny stands above the bar and never on it.
            Row(verticalAlignment = Alignment.CenterVertically) { StorageWords(library, Modifier.weight(1f)); Tiny(mood, Modifier.size(92.dp)) }
            StorageBar(storage)
            StorageLegend(storage)
        }
        if (storage.almostFull) Button(onLargest) { Text(stringResource(R.string.library_show_largest)) }
    }
}

@Composable
private fun SmallStorageCard(library: DownloadedLibrary, loading: Boolean, filter: LibraryFilter) {
    val storage = library.storage
    val resources = LocalResources.current
    StorageSurface(storage.almostFull, Modifier, 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Formatters.formatBytes(storage.used, resources), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text(stringResource(R.string.library_free, Formatters.formatBytes(storage.free, resources)), style = MaterialTheme.typography.bodySmall)
            }
            Tiny(storageMood(filter, loading, storage.almostFull), Modifier.size(50.dp))
        }
        StorageBar(storage)
    }
}

/** Beside the list while no model is open: what fills the storage, the largest first. */
@Composable
private fun StoragePane(library: DownloadedLibrary, loading: Boolean, filter: LibraryFilter, onLargest: () -> Unit, onOpen: (String) -> Unit) {
    val resources = LocalResources.current
    val largest = remember(library) { (library.texts + library.pictures).sortedByDescending { it.bytes }.take(6) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 2.dp, end = 16.dp, top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StorageCard(library, true, loading, filter, onLargest)
        if (largest.isNotEmpty()) Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Column(Modifier.padding(vertical = 12.dp)) {
                Text(stringResource(R.string.library_largest), Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                largest.forEach { model ->
                    Surface({ onOpen(model.key) }, Modifier.fillMaxWidth(), color = Color.Transparent) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (model) {
                                is TextModel -> TextModelLogo(model.maker, model.name, 38.dp)
                                is PictureModel -> PictureCover(model.model.manifest, model.cover, 38.dp)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row {
                                    Text(model.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                    Text(Formatters.formatBytes(model.bytes, resources), fontWeight = FontWeight.Bold)
                                }
                                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                                    Box(Modifier.fillMaxWidth(model.bytes.toFloat() / largest.first().bytes.coerceAtLeast(1)).fillMaxHeight()
                                        .background(if (model is PictureModel) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary, CircleShape))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- filters and sorting ----

private val filters = LibraryFilter.entries.filter { it != LibraryFilter.IMAGE || BuildConfig.IMAGE_STUDIO_PREVIEW }

private val LibraryFilter.label get() = when (this) {
    LibraryFilter.ALL -> R.string.library_all
    LibraryFilter.TEXT -> R.string.library_text
    LibraryFilter.IMAGE -> R.string.library_image
    LibraryFilter.ESSENTIAL -> R.string.library_essentials
}

private val LibraryFilter.icon get() = when (this) {
    LibraryFilter.ALL -> Icons.Outlined.Layers
    LibraryFilter.TEXT -> Icons.Outlined.ChatBubbleOutline
    LibraryFilter.IMAGE -> Icons.Outlined.Image
    LibraryFilter.ESSENTIAL -> Icons.Outlined.AutoAwesome
}

@Composable
private fun FilterChips(library: DownloadedLibrary, filter: LibraryFilter, onFilter: (LibraryFilter) -> Unit, modifier: Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        filters.forEach { item ->
            FilterChip(filter == item, { onFilter(item) }, { Text(stringResource(item.label) + " " + library.count(item), fontWeight = FontWeight.SemiBold) }, shape = RoundedCornerShape(12.dp))
        }
    }
}

@Composable
private fun FilterRows(library: DownloadedLibrary, filter: LibraryFilter, onFilter: (LibraryFilter) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.selectableGroup()) {
        filters.forEach { item ->
            val on = filter == item
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).background(if (on) colors.secondaryContainer else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onFilter(item) }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val ink = if (on) colors.onSecondaryContainer else colors.onSurface
                Icon(item.icon, null, Modifier.size(18.dp), tint = ink)
                Text(stringResource(item.label), Modifier.weight(1f), color = ink, style = MaterialTheme.typography.labelLarge)
                Text("${library.count(item)}", color = ink, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private class SortLook(val title: Int, val hint: Int?, val icon: ImageVector)

private val LibrarySort.look get() = when (this) {
    LibrarySort.RECENT -> SortLook(R.string.library_sort_recent, R.string.library_sort_recent_hint, Icons.Outlined.Schedule)
    LibrarySort.NEWEST -> SortLook(R.string.library_sort_newest, null, Icons.Outlined.CalendarToday)
    LibrarySort.NAME -> SortLook(R.string.library_sort_name, null, Icons.Outlined.SortByAlpha)
    LibrarySort.LARGEST -> SortLook(R.string.library_sort_largest, R.string.library_sort_largest_hint, Icons.Outlined.Expand)
    LibrarySort.SMALLEST -> SortLook(R.string.library_sort_smallest, null, Icons.Outlined.Compress)
    LibrarySort.FASTEST -> SortLook(R.string.library_sort_fastest, R.string.library_sort_fastest_hint, Icons.Outlined.Bolt)
}

/** Says how the list is sorted. The choices open where there is room for them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortButton(sort: LibrarySort, onSort: (LibrarySort) -> Unit, layout: LibraryLayout) {
    var open by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.library_sort)
    val now = stringResource(sort.look.title)
    val choose = { choice: LibrarySort -> open = false; onSort(choice) }
    Box {
        TextButton({ open = true }, Modifier.clearAndSetSemantics { contentDescription = "$title: $now"; role = Role.Button; onClick(title) { open = true; true } }) {
            Icon(Icons.AutoMirrored.Filled.Sort, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(now, maxLines = 1)
        }
        if (layout == LibraryLayout.GRID || layout == LibraryLayout.PANES) DropdownMenu(open, { open = false }, shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.widthIn(max = 340.dp).padding(horizontal = 10.dp)) { SortChoices(title, sort, 1, choose) }
        }
    }
    if (open && layout == LibraryLayout.LIST) ModalBottomSheet({ open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) { SortChoices(title, sort, 1, choose) }
    }
    if (open && layout == LibraryLayout.SIDE) Dialog({ open = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = 620.dp).padding(16.dp), RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { SortChoices(title, sort, 2, choose) }
        }
    }
}

@Composable
private fun ColumnScope.SortChoices(title: String, sort: LibrarySort, columns: Int, onSort: (LibrarySort) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(title, Modifier.padding(start = 10.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
    Column(Modifier.selectableGroup()) {
        LibrarySort.entries.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    val on = item == sort
                    val ink = if (on) colors.onPrimaryContainer else colors.onSurface
                    Row(
                        Modifier.weight(1f).heightIn(min = 54.dp).clip(RoundedCornerShape(16.dp)).background(if (on) colors.primaryContainer else Color.Transparent)
                            .selectable(on, role = Role.RadioButton) { onSort(item) }.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(item.look.icon, null, Modifier.size(22.dp), tint = ink)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(item.look.title), color = ink, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            item.look.hint?.let { Text(stringResource(it), color = ink.copy(alpha = .8f), style = MaterialTheme.typography.bodySmall) }
                        }
                        if (on) Icon(Icons.Filled.Check, null, tint = ink)
                    }
                }
            }
        }
    }
}

// ---- messages ----

@Composable
private fun Loading(columns: Int) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(Gap), horizontalAlignment = Alignment.CenterHorizontally) {
        Tiny(TinyMood.CURIOUS, Modifier.size(104.dp))
        repeat(3) { Row(horizontalArrangement = Arrangement.spacedBy(Gap)) { repeat(columns) { LibraryCardPlaceholder(Modifier.weight(1f)) } } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Message(mood: TinyMood, title: String, message: String, fill: Boolean = true, beside: Boolean = false, buttons: @Composable () -> Unit) {
    val words: @Composable (Alignment.Horizontal, TextAlign) -> Unit = { side, align ->
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, textAlign = align)
        Text(message, Modifier.widthIn(max = 420.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, side), itemVerticalAlignment = Alignment.CenterVertically) { buttons() }
    }
    val outer = if (fill) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth()
    if (beside) Row(outer.padding(24.dp), Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Tiny(mood, Modifier.size(170.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { words(Alignment.Start, TextAlign.Start) }
    } else Column(outer.padding(24.dp), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Tiny(mood, Modifier.size(150.dp))
        words(Alignment.CenterHorizontally, TextAlign.Center)
    }
}

@Composable
private fun MessageButton(icon: ImageVector, text: String, strong: Boolean, onClick: () -> Unit) {
    val content: @Composable () -> Unit = {
        Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(text)
    }
    if (strong) Button(onClick) { content() } else OutlinedButton(onClick) { content() }
}
