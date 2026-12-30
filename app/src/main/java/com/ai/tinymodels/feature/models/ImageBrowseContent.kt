package com.ai.tinymodels.feature.models

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelRecommender
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip
import com.ai.tinymodels.core.ui.components.PublisherLogo
import com.ai.tinymodels.core.ui.components.bottomSheetSafePadding
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.feed.FeedMessage
import com.ai.tinymodels.data.imagegen.collections.ImageCollectionRepository
import com.ai.tinymodels.data.imagegen.hub.HubImageSort
import com.ai.tinymodels.feature.models.screens.CollectionsEntryCard
import com.ai.tinymodels.domain.model.ImageModelFamily

/**
 * The Image side of Browse: models TinyModels has tested first, then compatible models found
 * on Hugging Face. Each row reads like a chat model card: who made it, what it is, how big.
 */
@Composable
internal fun ImageBrowseContent(
    query: String,
    options: ImageBrowseOptions,
    onModelDetails: (String) -> Unit,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    vm: ImageHubBrowseViewModel = hiltViewModel(),
    onOpenCollections: (() -> Unit)? = null,
) {
    val installed by vm.installed.collectAsStateWithLifecycle()
    val installedFailed by vm.installedFailed.collectAsStateWithLifecycle()
    val device by vm.device.collectAsStateWithLifecycle()
    val community by vm.hubState.collectAsStateWithLifecycle()
    val stats by vm.catalogStats.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val ram = device?.totalRamMb ?: vm.totalRamMb
    val showHub = BuildConfig.IMAGE_HUB_BROWSE
    val order = when (options.sort) {
        ImageBrowseSort.RECENT -> HubImageSort.UPDATED
        ImageBrowseSort.SMALLEST -> HubImageSort.SMALLEST
        else -> HubImageSort.DOWNLOADS
    }
    LaunchedEffect(query, order, showHub) { if (showHub) vm.update(query, order) }

    val ranked = remember(ram) { ImageModelRecommender.recommend(ram) }
    // Models TinyModels has checked are Hugging Face repos too; they join the same list.
    val catalogRows = imageBrowseSections(
        ranked, query, ranked.associate { it.manifest.id to resources.getString(it.manifest.displayNameRes) },
        installed.orEmpty(), options,
    ).flatMap { it.rows }.map { row ->
        val repo = imageCatalogRepo(row.manifest)
        val repoStats = repo?.let(stats::get)
        ImageListRow(
            route = if (showHub && repo != null) imageHubRoute(repo) else row.manifest.id,
            title = resources.getString(row.manifest.displayNameRes),
            publisher = imageBrowsePublisher(row),
            tested = true,
            files = listOf(row.manifest),
            downloads = repoStats?.downloads,
            likes = repoStats?.likes,
            lastModified = repoStats?.lastModified,
        )
    }
    val catalogDigests = remember { ImageModelCatalog.entries.flatMap { it.files }.mapTo(hashSetOf()) { it.sha256.lowercase() } }
    val hubRows = imageCommunityRows(community.rows, catalogDigests, installed.orEmpty(), ram, options)
    val rows = imageBrowseList(catalogRows, if (showHub) hubRows else emptyList(), options)
    val waitingForInstalls = options.installed != ImageInstalledFilter.ALL && installed == null

    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && LocalDensity.current.fontScale <= 1.3f
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(if (wide) 2 else 1),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showHub && onOpenCollections != null) fullWidth("collections") {
                CollectionsEntryCard(
                    onOpenCollections, owners = ImageCollectionRepository.OWNERS.take(4), subtitle = stringResource(R.string.image_collections_entry),
                )
            }
            if (installedFailed && options.installed != ImageInstalledFilter.ALL) {
                fullWidth("installed-error") { ImageBrowseLoadFailure(vm::observeInstalled) }
            } else if (waitingForInstalls) {
                fullWidth("installed-loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            if (!waitingForInstalls) {
                items(rows, key = { it.route }) { row ->
                    ImageModelListCard(row, { onModelDetails(row.route) }, Modifier.animateItem())
                }
                if (showHub) hubFooter(community, rows.isEmpty(), vm::loadMore)
                else if (rows.isEmpty()) {
                    fullWidth("empty") { FeedMessage(FeedAnimation.EMPTY, stringResource(R.string.models_image_no_matches)) }
                }
            }
        }
    }
}

private fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Loading, offline, empty and "Load more" states under the Hugging Face results. */
private fun LazyGridScope.hubFooter(state: ImageHubBrowseState, empty: Boolean, loadMore: () -> Unit) {
    when {
        state.loading && empty -> {
            fullWidth("hub-skeleton-1") { SkeletonCard() }
            fullWidth("hub-skeleton-2") { SkeletonCard() }
            fullWidth("hub-checking") { CheckingRow() }
        }
        state.loading -> fullWidth("hub-checking") { CheckingRow() }
        state.failed && state.offline -> fullWidth("hub-offline") {
            HubNotice(Icons.Outlined.CloudOff, stringResource(R.string.models_image_hub_offline), loadMore)
        }
        state.failed -> fullWidth("hub-failed") { ImageBrowseLoadFailure(loadMore) }
        empty && state.next == null -> fullWidth("hub-empty") {
            Text(
                stringResource(R.string.models_image_hub_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
    if (!state.loading && !state.failed && state.next != null) {
        fullWidth("hub-more") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                OutlinedButton(onClick = loadMore) { Text(stringResource(R.string.models_load_more)) }
            }
        }
    }
}

/**
 * One image model, laid out like a chat model card: logo, name with the format badge, publisher,
 * then one line saying what it is (image model, family, size) and one line of stats.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImageModelListCard(row: ImageListRow, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val range = row.sizeRange
    val size = if (range.first == range.last) Formatters.formatBytes(range.first, resources)
        else Formatters.formatBytes(range.first, resources) + "–" + Formatters.formatBytes(range.last, resources)
    val families = row.files.map { imageFamilyLabel(it.family) }.distinct()
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PublisherLogo(publisher = row.publisher, fallbackLetter = row.title)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        row.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    ImageFormatBadge()
                }
                if (row.publisher.isNotBlank()) {
                    Text(
                        stringResource(R.string.models_by_author, row.publisher),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModelKindChip(ModelKind.IMAGE)
                    families.forEach { ImageSpecChip(it) }
                    ImageSpecChip(size)
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.downloads?.let { count ->
                        val text = Formatters.formatCount(count)
                        ImageStat(Icons.Filled.FileDownload, text, stringResource(R.string.models_card_downloads_desc, text))
                    }
                    row.likes?.let { count ->
                        val text = Formatters.formatCount(count)
                        ImageStat(Icons.Filled.Favorite, text, stringResource(R.string.models_card_likes_desc, text))
                    }
                    val files = pluralStringResource(R.plurals.models_file_count, row.fileCount, row.fileCount)
                    ImageStat(Icons.Filled.FolderCopy, files, files)
                    row.lastModified?.takeIf { it.isNotBlank() }?.let { date ->
                        val formatted = Formatters.formatDate(date, resources)
                        ImageStat(Icons.Filled.CalendarMonth, formatted, stringResource(R.string.models_updated_on, formatted))
                    }
                }
            }
        }
    }
}

/** A grey card shaped like a model row, pulsing while Hugging Face results are checked. */
@Composable
private fun SkeletonCard() {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    val block = MaterialTheme.colorScheme.surfaceContainerHighest
    Card(
        modifier = Modifier.fillMaxWidth().alpha(pulse).clearAndSetSemantics { },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(44.dp).background(block, RoundedCornerShape(14.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth(0.75f).height(14.dp).background(block, RoundedCornerShape(7.dp)))
                Box(Modifier.fillMaxWidth(0.45f).height(12.dp).background(block, RoundedCornerShape(6.dp)))
            }
        }
    }
}

@Composable
private fun CheckingRow() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.models_image_hub_checking), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun HubNotice(icon: ImageVector, text: String, retry: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = retry) { Text(stringResource(R.string.common_retry)) }
    }
}

@Composable
internal fun ImageBrowseLoadFailure(retry: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.image_downloads_load_failed), Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error)
        TextButton(onClick = retry) { Text(stringResource(R.string.common_retry)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageBrowseOptionsSheet(
    options: ImageBrowseOptions,
    onApply: (ImageBrowseOptions) -> Unit,
    onDismiss: () -> Unit,
    sortOnly: Boolean = false,
) {
    var fitOnly by rememberSaveable(options.fitOnly) { mutableStateOf(options.fitOnly) }
    var installed by rememberSaveable(options.installed) { mutableStateOf(options.installed) }
    var family by rememberSaveable(options.family) { mutableStateOf(options.family) }
    var sort by rememberSaveable(options.sort) { mutableStateOf(options.sort) }
    val title = if (sortOnly) R.string.feed_sort else R.string.feed_filter
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.bottomSheetTopSafePadding(),
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(Modifier.fillMaxWidth().bottomSheetSafePadding().padding(horizontal = 20.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text(stringResource(title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                if (sortOnly) {
                    Column(Modifier.selectableGroup()) {
                        listOf(
                            ImageBrowseSort.RECOMMENDED to R.string.models_image_sort_recommended,
                            ImageBrowseSort.DOWNLOADS to R.string.models_image_sort_downloads,
                            ImageBrowseSort.RECENT to R.string.models_image_sort_updated,
                            ImageBrowseSort.SMALLEST to R.string.models_image_sort_smallest,
                        ).forEach { (choice, label) -> OptionRow(label, sort == choice) { sort = choice } }
                    }
                } else {
                    OptionGroup(R.string.models_image_filter_family) {
                        OptionRow(R.string.models_image_all_families, family == null) { family = null }
                        ImageModelFamily.entries.filterNot { it == ImageModelFamily.SDXL || it == ImageModelFamily.SSD1B }
                            .forEach { value -> OptionLabelRow(imageFamilyLabel(value), family == value) { family = value } }
                    }
                    OptionGroup(R.string.models_image_filter_memory) {
                        OptionRow(R.string.model_filter_all, !fitOnly) { fitOnly = false }
                        OptionRow(R.string.models_image_filter_fits, fitOnly) { fitOnly = true }
                    }
                    OptionGroup(R.string.models_image_filter_status) {
                        ImageInstalledFilter.entries.forEach { filter ->
                            OptionRow(when (filter) {
                                ImageInstalledFilter.ALL -> R.string.models_image_all_installs
                                ImageInstalledFilter.DOWNLOADED -> R.string.model_details_status_downloaded
                                ImageInstalledFilter.NOT_DOWNLOADED -> R.string.models_image_not_downloaded
                            }, installed == filter) { installed = filter }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    if (sortOnly) sort = ImageBrowseSort.RECOMMENDED
                    else {
                        fitOnly = false
                        installed = ImageInstalledFilter.ALL
                        family = null
                    }
                }) { Text(stringResource(R.string.feed_reset)) }
                Button(onClick = {
                    onApply(ImageBrowseOptions(fitOnly, installed, sort, family))
                    onDismiss()
                }) { Text(stringResource(R.string.feed_apply)) }
            }
        }
    }
}

@Composable
private fun OptionGroup(title: Int, content: @Composable () -> Unit) {
    HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 4.dp))
    Text(
        stringResource(title),
        modifier = Modifier.padding(vertical = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Column(Modifier.selectableGroup()) { content() }
}

@Composable
private fun OptionRow(label: Int, selected: Boolean, select: () -> Unit) =
    OptionLabelRow(stringResource(label), selected, select)

@Composable
private fun OptionLabelRow(label: String, selected: Boolean, select: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, onClick = select, role = Role.RadioButton),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Text(label)
    }
}
