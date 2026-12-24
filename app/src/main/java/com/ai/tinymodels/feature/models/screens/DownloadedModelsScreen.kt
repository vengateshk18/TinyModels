package com.ai.tinymodels.feature.models.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.components.DownloadedTextModelsHeader
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip
import com.ai.tinymodels.feature.imagegen.DownloadedImageModelsSection
import com.ai.tinymodels.feature.imagegen.DownloadedImageModelsViewModel
import com.ai.tinymodels.core.ui.components.DownloadedImportedBadge
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.feedAdFollows
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.EmptyState
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.feature.models.DownloadedModelsViewModel
import com.ai.tinymodels.feature.models.LegacyImageDownloadsViewModel
import com.ai.tinymodels.feature.models.components.ActiveDownloadsSection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadedModelsScreen(
    onBack: () -> Unit,
    onFileClick: (modelId: String, fileName: String) -> Unit = { _, _ -> },
    viewModel: DownloadedModelsViewModel = hiltViewModel(),
    onOpenImageModels: (() -> Unit)? = null,
    onImageModelClick: ((String) -> Unit)? = null,
) {
    val allDownloadedFiles by viewModel.downloadedFiles.collectAsStateWithLifecycle()
    val legacyViewModel = hiltViewModel<LegacyImageDownloadsViewModel>()
    val legacyImages by legacyViewModel.files.collectAsStateWithLifecycle()
    val legacyKeys = legacyImages.mapTo(mutableSetOf()) { it.row.modelId to it.row.fileName }
    val downloadedFiles = allDownloadedFiles.filterNot { (it.modelId to it.fileName) in legacyKeys }
    val allDownloadedBytes by viewModel.totalSizeBytes.collectAsStateWithLifecycle()
    val totalSize = (allDownloadedBytes - legacyImages.sumOf { it.row.sizeBytes }).coerceAtLeast(0L)
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()

    val imageModels = if (onImageModelClick != null) hiltViewModel<DownloadedImageModelsViewModel>() else null
    val installed = imageModels?.installed?.collectAsStateWithLifecycle()?.value
    val transfers = imageModels?.transfers?.collectAsStateWithLifecycle()?.value.orEmpty()

    // Pushed screen (no bottom nav bar) — consume full safeDrawing so the
    // Scaffold padding includes bottom nav-bar height and display cutout.
    val safeDrawing = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    Scaffold(
        contentWindowInsets = safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.downloaded_models_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    ) { padding ->
        if (downloadedFiles.isEmpty() && downloads.isEmpty() && imageModels == null && legacyImages.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    title = stringResource(R.string.downloaded_models_empty_title),
                    icon = Icons.Filled.Inventory2,
                    message = stringResource(R.string.downloaded_models_empty_message)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp,
                    bottom = 40.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (onImageModelClick != null && imageModels != null) {
                    item(key = "image_model_downloads") {
                        DownloadedImageModelsSection(
                            installed = installed,
                            transfers = transfers,
                            loadFailed = imageModels.loadFailed,
                            onManage = onOpenImageModels,
                            onImageModelClick = onImageModelClick,
                        )
                    }
                }
                if (legacyImages.isNotEmpty()) {
                    item(key = "legacy_image_model_downloads") {
                        LegacyImageDownloads(files = legacyImages, viewModel = legacyViewModel)
                    }
                }
                if (downloads.isNotEmpty()) {
                    item {
                        ActiveDownloadsSection(
                            downloads = downloads,
                            onPause = viewModel::pauseDownload,
                            onResume = viewModel::resumeDownload,
                            onCancel = viewModel::cancelDownload
                        )
                    }
                }
                if (downloadedFiles.isNotEmpty()) item(key = "text_models_header") {
                    DownloadedTextModelsHeader()
                }
                if (downloadedFiles.isNotEmpty()) item {
                    Text(
                        stringResource(
                            R.string.downloaded_models_storage_used,
                            Formatters.formatBytes(totalSize, LocalContext.current.resources)
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                itemsIndexed(downloadedFiles, key = { _, file -> "${file.modelId}/${file.fileName}" }) { index, file ->
                    Column {
                        DownloadedFileRow(
                            file = file,
                            onClick = { onFileClick(file.modelId, file.fileName) }
                        )
                        if (feedAdFollows(index, 4)) NativeAdSlot(AdPlacement.DownloadedModelsList)
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadedFileRow(
    file: DownloadedModelFile,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.AutoMirrored.Filled.InsertDriveFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        file.fileName.substringAfterLast("/"),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (file.isImported) {
                        Spacer(modifier = Modifier.width(8.dp))
                        DownloadedImportedBadge()
                    }
                    if (file.fileName.isVisionProjectorFile()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        VisionProjectorTag()
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    file.modelId,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModelKindChip(ModelKind.TEXT)
                    Text(
                        "${file.format.displayName} · ${Formatters.formatBytes(file.sizeBytes, LocalContext.current.resources)}",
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

@Composable
private fun VisionProjectorTag() {
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)
    ) {
        Text(
            stringResource(R.string.downloaded_file_projector_title),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

