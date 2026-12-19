package com.ai.tinymodels.feature.imagegen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelRecommender
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.DownloadedImportedBadge
import com.ai.tinymodels.core.ui.components.ErrorState
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadedImageModelDetailScreen(
    imageModelId: String,
    onBack: () -> Unit,
    onGenerate: (String) -> Unit,
    viewModel: DownloadedImageModelsViewModel = hiltViewModel(),
) {
    val installed by viewModel.installed.collectAsStateWithLifecycle()
    val model = installed?.firstOrNull { it.id == imageModelId }
    val deleting = viewModel.deletingId == imageModelId
    val exporting = viewModel.exportingId == imageModelId
    var confirmRemoval by rememberSaveable(imageModelId) { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) viewModel.export(imageModelId, folder)
    }
    BackHandler(enabled = deleting || exporting) {}
    LaunchedEffect(viewModel.removedId) {
        if (viewModel.removedId == imageModelId) onBack()
    }
    LaunchedEffect(viewModel.exportResult, model) {
        val result = viewModel.exportResult ?: return@LaunchedEffect
        val name = model?.manifest?.files?.singleOrNull()?.name.orEmpty()
        snackbar.showSnackbar(
            if (result) resources.getString(R.string.downloaded_file_exported, name)
            else resources.getString(R.string.image_model_export_failed)
        )
        viewModel.consumeExportResult()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.image_downloads_detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !deleting && !exporting) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                installed == null && !viewModel.loadFailed -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                model == null -> ErrorState(
                    title = stringResource(R.string.downloaded_file_not_found_title),
                    message = stringResource(
                        if (viewModel.loadFailed) R.string.image_downloads_load_failed else R.string.downloaded_file_error_not_on_disk
                    ),
                    onRetry = onBack,
                    retryLabel = stringResource(R.string.downloaded_file_go_back),
                )
                else -> DownloadedImageModelDetailContent(
                    model = model,
                    exporting = exporting,
                    deleting = deleting,
                    removalFailed = viewModel.removeFailed,
                    onGenerate = { onGenerate(model.id) },
                    onExport = { picker.launch(null) },
                    onCancelExport = viewModel::cancelExport,
                    onDelete = { confirmRemoval = true },
                )
            }
        }
    }

    if (confirmRemoval && model != null) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text(stringResource(R.string.image_downloads_remove, stringResource(model.manifest.displayNameRes))) },
            text = { Text(stringResource(R.string.image_downloads_remove_body)) },
            confirmButton = {
                TextButton(onClick = { confirmRemoval = false; viewModel.remove(model.id) }) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoval = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadedImageModelDetailContent(
    model: ImageModel,
    exporting: Boolean,
    deleting: Boolean,
    removalFailed: Boolean,
    onGenerate: () -> Unit,
    onExport: () -> Unit,
    onCancelExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val manifest = model.manifest
    val enabled = !exporting && !deleting
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
        ) {
            Row(
                Modifier.padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StudioModelGlyph(manifest, size = 52.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(manifest.displayNameRes),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onPrimaryContainer,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ModelKindChip(ModelKind.IMAGE)
                        if (model.isImported) DownloadedImportedBadge()
                    }
                }
            }
        }

        Button(onClick = onGenerate, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.image_downloads_use), modifier = Modifier.padding(start = 8.dp))
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ImageDetailAttribute(
                    stringResource(R.string.downloaded_file_size),
                    Formatters.formatBytes(manifest.files.sumOf { it.sizeBytes }, resources),
                )
                ImageDetailAttribute(
                    stringResource(R.string.image_gallery_dimensions),
                    "${manifest.defaultWidth} × ${manifest.defaultHeight}",
                )
                Text(
                    stringResource(speedLabel(ImageModelRecommender.speed(manifest))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                for (file in manifest.files) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.InsertDriveFile, null, Modifier.size(18.dp), tint = colors.primary)
                        Text(file.name, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        OutlinedButton(
            onClick = onExport,
            enabled = enabled && manifest.files.size == 1,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(Icons.Filled.Folder, null, modifier = Modifier.size(20.dp))
            Text(
                stringResource(if (exporting) R.string.downloaded_file_exporting else R.string.image_model_export),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (exporting) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = onCancelExport, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.common_cancel))
            }
        }
        if (removalFailed) {
            Text(stringResource(R.string.image_downloads_remove_failed), color = colors.error)
        }
        TextButton(onClick = onDelete, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Filled.DeleteOutline, null, modifier = Modifier.size(20.dp), tint = if (enabled) colors.error else colors.onSurfaceVariant)
            Text(
                stringResource(if (deleting) R.string.downloaded_file_deleting else R.string.downloaded_file_delete),
                color = if (enabled) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun ImageDetailAttribute(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
