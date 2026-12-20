package com.ai.tinymodels.feature.models.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.DownloadedImportedBadge
import com.ai.tinymodels.core.ui.components.ErrorState
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.feature.models.DownloadedFileDetailViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadedFileDetailScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    onStartChat: (preferredModelId: String) -> Unit,
    onServeModel: (path: String) -> Unit,
    viewModel: DownloadedFileDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    BackHandler(enabled = uiState.isDeleting) {}

    // SAF folder picker for per-file export.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.exportFile(it)
        }
    }

    LaunchedEffect(uiState.exportMessage) {
        uiState.exportMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeExportMessage()
        }
    }

    val safeDrawing = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    Scaffold(
        contentWindowInsets = safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.downloaded_file_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !uiState.isDeleting) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                uiState.isLoading ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                uiState.error != null ->
                    ErrorState(
                        message = uiState.error!!,
                        title = stringResource(R.string.downloaded_file_not_found_title),
                        onRetry = onBack,
                        retryLabel = stringResource(R.string.downloaded_file_go_back)
                    )
                uiState.fileInfo != null ->
                    FileDetailContent(
                        fileInfo = uiState.fileInfo!!,
                        isLoadingModel = uiState.isLoadingModel,
                        loadModelError = uiState.loadModelError,
                        isDeleting = uiState.isDeleting,
                        deleteError = uiState.deleteError,
                        isExporting = uiState.isExporting,
                        ggufContextTokens = uiState.ggufContextTokens,
                        mmprojPresent = uiState.mmprojPresent,
                        onStartChat = { viewModel.onStartChat(onStartChat) },
                        onServeModel = onServeModel,
                        onDelete = { showDeleteDialog = true },
                        onExport = { exportLauncher.launch(null) },
                        onClearLoadError = viewModel::clearLoadError
                    )
            }
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            title = { Text(stringResource(R.string.downloaded_file_delete_title)) },
            text = {
                Text(stringResource(R.string.downloaded_file_delete_body))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.onDelete { parentModelDeleted ->
                            val message = if (parentModelDeleted) {
                                R.string.downloaded_model_deleted
                            } else {
                                R.string.downloaded_file_deleted
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            onDeleted()
                        }
                    }
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FileDetailContent(
    fileInfo: DownloadedModelFile,
    isLoadingModel: Boolean,
    loadModelError: String?,
    isDeleting: Boolean,
    isExporting: Boolean,
    ggufContextTokens: Int?,
    mmprojPresent: Boolean,
    onStartChat: () -> Unit,
    onServeModel: (String) -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onClearLoadError: () -> Unit,
    adContent: @Composable (Boolean) -> Unit = { DownloadedTextDetailAd(it) },
    deleteError: String? = null,
) {
    val name = fileInfo.fileName.substringAfterLast('/')
    val use = remember(fileInfo) { DownloadedTextFileUse.forFile(fileInfo) }
    val isProjector = use.kind == DownloadedTextFileUse.Kind.PROJECTOR
    val isRunnable = use.kind == DownloadedTextFileUse.Kind.CHAT
    val directory = fileInfo.localPath?.takeIf { it.isNotBlank() }
    val available = !isLoadingModel && !isDeleting && !isExporting
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(fileInfo.modelId, fileInfo.fileName) { mutableStateOf(false) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxSize()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (isProjector) {
                            Text(stringResource(R.string.downloaded_file_projector_title), style = MaterialTheme.typography.labelLarge)
                        } else if (isRunnable) {
                            ModelKindChip(ModelKind.TEXT)
                        }
                        if (fileInfo.isImported) DownloadedImportedBadge()
                        else Text(stringResource(R.string.model_details_status_downloaded), style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant)
                    }
                    SelectionContainer {
                        Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(fileInfo.format.displayName, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                        if (fileInfo.sizeBytes > 0) {
                            Text(Formatters.formatBytes(fileInfo.sizeBytes, LocalContext.current.resources),
                                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        }
                    }
                    if (isRunnable) {
                        Button(onClick = onStartChat, enabled = available, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            if (isLoadingModel) WorkingIndicator() else Icon(Icons.AutoMirrored.Filled.Chat, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(if (isLoadingModel) R.string.downloaded_file_loading_model else R.string.downloaded_file_start_chat))
                        }
                    } else {
                        Text(when {
                            isProjector -> stringResource(R.string.downloaded_file_projector_error)
                            else -> stringResource(R.string.model_details_unsupported_format_body, name)
                        }, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }

            loadModelError?.let { message ->
                Surface(color = colors.errorContainer, contentColor = colors.onErrorContainer, shape = MaterialTheme.shapes.medium) {
                    Row(Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.ErrorOutline, null, Modifier.size(20.dp))
                        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = onClearLoadError) {
                            Icon(Icons.Filled.Close, stringResource(R.string.common_dismiss))
                        }
                    }
                }
            }

            val expandState = stringResource(if (expanded) R.string.thinking_expanded else R.string.thinking_collapsed)
            Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
                        .semantics { stateDescription = expandState }
                        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Folder, null, tint = colors.primary)
                    Text(stringResource(R.string.downloaded_text_file_details), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                }
                AnimatedVisibility(expanded) {
                    Column(Modifier.padding(start = 16.dp, bottom = 16.dp, end = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HorizontalDivider()
                        InfoRow(stringResource(R.string.downloaded_file_model_id), fileInfo.modelId)
                        directory?.let { InfoRow(stringResource(R.string.downloaded_file_location), it) }
                        ggufContextTokens?.takeIf { it > 0 }?.let { count ->
                            InfoRow(stringResource(R.string.model_details_context_length), stringResource(R.string.chat_room_tokens_label, count))
                        }
                        if (mmprojPresent) Text(stringResource(R.string.model_details_vision_supported), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            use.servePath?.let { path ->
                OutlinedButton(onClick = { onServeModel(path) }, enabled = available,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Dns, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.server_serve_model))
                }
            }
            OutlinedButton(onClick = onExport, enabled = available, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                if (isExporting) WorkingIndicator() else Icon(Icons.Filled.Share, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (isExporting) R.string.downloaded_file_exporting else R.string.downloaded_file_export))
            }

            HorizontalDivider()
            TextButton(onClick = onDelete, enabled = available, colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                if (isDeleting) WorkingIndicator() else Icon(Icons.Filled.Delete, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (isDeleting) R.string.downloaded_file_deleting else R.string.downloaded_file_delete))
            }

            deleteError?.let {
                Text(it, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                    color = colors.error, style = MaterialTheme.typography.bodySmall)
            }
            adContent(available)
        }
    }
}

@Composable
private fun DownloadedTextDetailAd(eligible: Boolean) {
    NativeAdSlot(AdPlacement.DownloadedModel, eligible = eligible)
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun WorkingIndicator() {
    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
}
