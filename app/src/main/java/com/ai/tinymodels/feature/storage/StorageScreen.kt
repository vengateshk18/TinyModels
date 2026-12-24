package com.ai.tinymodels.feature.storage

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Description
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.ThemeMode
import java.text.NumberFormat

@Composable
fun StorageScreen(
    onBack: () -> Unit,
    viewModel: StorageViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    StorageDashboard(
        state = state,
        onBack = onBack,
        refresh = viewModel::refresh,
        consumeMessage = viewModel::consumeMessage,
        ad = { eligible -> NativeAdSlot(AdPlacement.Storage, eligible = eligible, verticalSpacing = 8.dp) },
        remove = { target ->
            when (target) {
                is StorageRemoval.Model -> viewModel.deleteDownloadedModelFile(target.file.modelId, target.file.fileName)
                is StorageRemoval.Partial -> viewModel.deletePartialDownload(target.file)
                is StorageRemoval.Orphan -> viewModel.deleteOrphanFile(target.file.path)
                is StorageRemoval.Chat -> viewModel.deleteChat(target.chat.chatId)
                StorageRemoval.All.CHATS -> viewModel.clearChats()
                StorageRemoval.All.IMAGES -> viewModel.clearChatImages()
                StorageRemoval.All.GENERATED -> viewModel.clearGeneratedImages()
                StorageRemoval.All.IMAGE_MODELS -> viewModel.clearImageModels()
                StorageRemoval.All.WALLPAPERS -> viewModel.clearChatWallpapers()
                StorageRemoval.All.GAMES -> viewModel.clearGames()
                StorageRemoval.All.DOCUMENTS -> viewModel.clearDocuments()
                StorageRemoval.All.ADD_ONS -> viewModel.clearAddOns()
                StorageRemoval.All.DISCOVER -> viewModel.clearDiscoverCache()
                StorageRemoval.All.PDFS -> viewModel.clearPaperPdfs()
                StorageRemoval.All.FOLLOWS -> viewModel.clearDiscoverFollows()
                StorageRemoval.All.READING -> viewModel.clearReadingPositions()
                StorageRemoval.All.MEDIA -> viewModel.clearAppCache()
                StorageRemoval.All.RESET -> viewModel.resetAppData()
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StorageDashboard(
    state: StorageUiState,
    onBack: () -> Unit,
    refresh: () -> Unit,
    consumeMessage: () -> Unit,
    remove: (StorageRemoval) -> Unit,
    ad: @Composable (Boolean) -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val snackbars = remember { SnackbarHostState() }
    val success = state as? StorageUiState.Success
    var selected by rememberSaveable { mutableStateOf<StorageArea?>(null) }
    // Only the open category survives recreation. Never save file paths, chat titles or a pending delete.
    var pending by remember { mutableStateOf<StorageRemoval?>(null) }
    LaunchedEffect(success?.message) {
        success?.message?.let {
            snackbars.showSnackbar(it)
            consumeMessage()
        }
    }

    Scaffold(
        containerColor = colors.surfaceContainerLow,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        snackbarHost = { SnackbarHost(snackbars) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.storage_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    IconButton(onClick = refresh, enabled = success != null && !success.busy) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.storage_refresh))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainerHigh)
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            if (success == null) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (state is StorageUiState.Error) {
                        Icon(Icons.Filled.WarningAmber, null, tint = colors.error, modifier = Modifier.size(36.dp))
                        Text(state.message)
                        FilledTonalButton(onClick = refresh) { Text(stringResource(R.string.common_retry)) }
                    } else {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.storage_refreshing))
                    }
                }
            } else {
                Column(Modifier.widthIn(max = 1040.dp).fillMaxSize()) {
                    if (success.busy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            success.actionInProgress ?: stringResource(R.string.storage_refreshing),
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    StorageOverview(
                        breakdown = success.breakdown,
                        enabled = !success.busy,
                        select = { selected = it },
                        reset = { pending = StorageRemoval.All.RESET },
                        ad = { ad(!success.busy && pending == null) }
                    )
                }
            }
        }
    }
    if (success != null && !success.busy) {
        selected?.let { area ->
            StorageDetailsSheet(
                area = area,
                breakdown = success.breakdown,
                dismiss = { selected = null },
                request = { pending = it }
            )
        }
    }
    pending?.let { target ->
        if (success == null || !success.canConfirm(target)) {
            LaunchedEffect(target) { pending = null }
        } else {
            RemovalConfirmation(
                target = target,
                dismiss = { pending = null },
                confirm = {
                    pending = null
                    selected = null
                    remove(target)
                }
            )
        }
    }
}

@Composable
private fun StorageOverview(
    breakdown: StorageBreakdown,
    enabled: Boolean,
    select: (StorageArea) -> Unit,
    reset: () -> Unit,
    ad: @Composable () -> Unit
) {
    val columns = GridCells.Adaptive(304.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))
    LazyVerticalGrid(
        columns = columns,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "usage", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                ad()
                HeroStorageCard(breakdown)
            }
        }
        item(key = "manage", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                stringResource(R.string.storage_manage),
                Modifier.padding(top = 10.dp, start = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        items(breakdown.visibleAreas(BuildConfig.IMAGE_STUDIO_PREVIEW), key = { it.name }) { area ->
            StorageAreaCard(area, breakdown, enabled) { select(area) }
        }
        item(key = "reset", span = { GridItemSpan(maxLineSpan) }) {
            Surface(
                onClick = reset, enabled = enabled, shape = RoundedCornerShape(20.dp),
                color = Color.Transparent, modifier = Modifier.padding(top = 8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.WarningAmber, null, tint = MaterialTheme.colorScheme.error)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.storage_reset_app),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.titleSmall
                        )
                        StorageCaption(stringResource(R.string.storage_reset_app_subtitle))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStorageCard(breakdown: StorageBreakdown) {
    val colors = MaterialTheme.colorScheme
    val dominant = StorageArea.entries.maxBy { breakdown.bytesFor(it) }
    val segments = StorageArea.entries.map { breakdown.shareFor(it) to it.tint() }
    val locale = LocalConfiguration.current.locales[0]
    val brush = Brush.linearGradient(
        listOf(lerp(colors.surfaceContainerLowest, colors.primaryContainer, .6f), colors.surfaceContainerLowest)
    )
    Column(
        Modifier.fillMaxWidth().background(brush, RoundedCornerShape(26.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Storage, null, tint = colors.primary, modifier = Modifier.size(20.dp))
            Text(
                stringResource(R.string.storage_total_tracked),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            measuredSize(breakdown.totalTrackedBytes),
            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold
        )
        Canvas(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(colors.surfaceVariant)) {
            var start = 0f
            segments.forEach { (fraction, color) ->
                val width = size.width * fraction
                if (width > 0f) drawRect(color, topLeft = Offset(start, 0f), size = Size(width, size.height))
                start += width
            }
        }
        if (breakdown.totalTrackedBytes > 0) {
            val share = remember(locale, breakdown.shareFor(dominant)) {
                NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }
                    .format(breakdown.shareFor(dominant).toDouble())
            }
            Row(
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.size(10.dp).background(dominant.tint(), CircleShape))
                Text(
                    stringResource(dominant.title()) + " · " + share,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
        StorageCaption(stringResource(R.string.storage_total_tracked_subtitle))
    }
}

@Composable
private fun StorageAreaCard(
    area: StorageArea,
    breakdown: StorageBreakdown,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val accent = area.tint()
    Surface(
        onClick = onClick, enabled = enabled,
        color = colors.surfaceContainerLowest, shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(42.dp).background(accent.copy(alpha = .12f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(area.icon(), null, tint = accent, modifier = Modifier.size(23.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(area.title()),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        measuredSize(breakdown.bytesFor(area)),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
                    )
                    when (area) {
                        StorageArea.MODELS -> StorageCaption(stringResource(R.string.storage_files_count, breakdown.downloadedModelItems.size))
                        StorageArea.CHATS -> StorageCaption(stringResource(R.string.storage_chats_summary, breakdown.chatCount, breakdown.messageCount))
                        StorageArea.GENERATED -> StorageCaption(stringResource(R.string.storage_images_count, breakdown.generatedImageCount))
                        StorageArea.IMAGE_MODELS -> StorageCaption(stringResource(R.string.storage_image_models_note))
                        StorageArea.GAMES -> StorageCaption(stringResource(R.string.storage_games_count, breakdown.gameCount))
                        StorageArea.DOCUMENTS -> StorageCaption(pluralStringResource(R.plurals.storage_documents_count, breakdown.documentCount, breakdown.documentCount))
                        StorageArea.ADD_ONS -> StorageCaption(stringResource(R.string.storage_addons_note))
                        StorageArea.DISCOVER -> StorageCaption(stringResource(R.string.storage_follows_count, breakdown.discoverFollowCount))
                        StorageArea.PARTIAL -> StorageCaption(stringResource(R.string.storage_files_count, breakdown.partialDownloadItems.size))
                        StorageArea.ORPHAN -> StorageCaption(stringResource(R.string.storage_files_count, breakdown.orphanFileItems.size))
                        StorageArea.MEDIA -> StorageCaption(stringResource(R.string.storage_media_note))
                    }
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun StorageCaption(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun measuredSize(bytes: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(bytes, locale) { formatMeasuredSize(bytes, locale) }
}

internal fun StorageArea.title(): Int = when (this) {
    StorageArea.MODELS -> R.string.storage_models_section
    StorageArea.CHATS -> R.string.storage_chats_db_section
    StorageArea.GENERATED -> R.string.storage_generated
    StorageArea.IMAGE_MODELS -> R.string.storage_image_models
    StorageArea.GAMES -> R.string.storage_games
    StorageArea.DOCUMENTS -> R.string.documents_title
    StorageArea.ADD_ONS -> R.string.storage_addons
    StorageArea.DISCOVER -> R.string.discover_title
    StorageArea.PARTIAL -> R.string.storage_partial_downloads
    StorageArea.ORPHAN -> R.string.storage_orphan_files
    StorageArea.MEDIA -> R.string.storage_app_cache
}

private fun StorageArea.icon(): ImageVector = when (this) {
    StorageArea.MODELS -> Icons.Filled.DownloadDone
    StorageArea.CHATS -> Icons.Filled.ChatBubbleOutline
    StorageArea.GENERATED -> Icons.Filled.Collections
    StorageArea.IMAGE_MODELS -> Icons.Filled.AutoAwesome
    StorageArea.GAMES -> Icons.Filled.SportsEsports
    StorageArea.DOCUMENTS -> Icons.Filled.Description
    StorageArea.ADD_ONS -> Icons.Filled.RecordVoiceOver
    StorageArea.DISCOVER -> Icons.Filled.Explore
    StorageArea.PARTIAL -> Icons.Filled.PauseCircleOutline
    StorageArea.ORPHAN -> Icons.Filled.FolderOpen
    StorageArea.MEDIA -> Icons.Filled.CleaningServices
}

@Composable
private fun StorageArea.tint(): Color = with(MaterialTheme.colorScheme) {
    when (this@tint) {
        StorageArea.MODELS -> primary
        StorageArea.CHATS -> tertiary
        StorageArea.GENERATED -> lerp(primary, tertiary, .4f)
        StorageArea.IMAGE_MODELS -> lerp(tertiary, secondary, .6f)
        StorageArea.GAMES -> secondary
        StorageArea.DOCUMENTS -> lerp(tertiary, primary, .7f)
        StorageArea.ADD_ONS -> lerp(secondary, tertiary, .3f)
        StorageArea.DISCOVER -> lerp(primary, secondary, .45f)
        StorageArea.PARTIAL -> lerp(tertiary, error, .55f)
        StorageArea.ORPHAN -> lerp(error, onSurface, .25f)
        StorageArea.MEDIA -> onSurfaceVariant
    }
}

private fun sampleStorage() = StorageUiState.Success(
    StorageBreakdown(
        downloadedModelsBytes = 1_860_000_000,
        downloadedModelItems = listOf(DownloadedModelStorageItem("gemma", "gemma.gguf", "Gemma", 1_860_000_000, "a")),
        databaseBytes = 4_586_000, chatImageBytes = 29_870_000, chatImageCount = 28,
        chatItems = listOf(ChatStorageItem("1", "Weather", 15), ChatStorageItem("2", "Photos", 23)),
        messageCount = 38, gameCount = 12, gamesBytes = 183_000, discoverCacheBytes = 64_000_000,
        discoverFollowCount = 4, paperPdfBytes = 87_500_000, paperPdfCount = 3, appCacheBytes = 12_408_000,
        partialDownloadBytes = 448_000_000,
        partialDownloadItems = listOf(PartialDownloadStorageItem(null, null, "model", "data", 448_000_000, "b"))
    )
)

@Preview(widthDp = 390, heightDp = 1150, showBackground = true)
@Composable
private fun StorageLightPreview() {
    TinyModelsTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        StorageDashboard(sampleStorage(), {}, {}, {}, {})
    }
}

@Preview(widthDp = 850, heightDp = 420, showBackground = true)
@Composable
private fun StorageWidePreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false, fontScale = 1.2f) {
        StorageDashboard(sampleStorage(), {}, {}, {}, {})
    }
}
