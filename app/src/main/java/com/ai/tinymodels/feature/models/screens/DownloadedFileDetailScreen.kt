package com.ai.tinymodels.feature.models.screens

import java.io.File
import com.ai.tinymodels.feature.models.downloaded.friendlyModelName
import com.ai.tinymodels.feature.models.downloaded.TextModelLogo
import com.ai.tinymodels.feature.models.downloaded.UseCard
import com.ai.tinymodels.feature.models.downloaded.DetailPart
import com.ai.tinymodels.feature.models.downloaded.DetailPage
import com.ai.tinymodels.feature.models.downloaded.ModelUseViewModel
import com.ai.tinymodels.feature.models.downloaded.ModelUse
import com.ai.tinymodels.feature.models.downloaded.CannotDeleteDialog
import com.ai.tinymodels.feature.models.downloaded.DeleteModelDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.DownloadedImportedBadge
import com.ai.tinymodels.core.ui.components.ErrorState
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip
import com.ai.tinymodels.core.ui.components.PublisherLogo
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.feature.models.DownloadedFileDetailViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadedFileDetailScreen(
    /** Null beside the list, where there is nothing to go back to. */
    onBack: (() -> Unit)?,
    onDeleted: () -> Unit,
    onStartChat: (preferredModelId: String) -> Unit,
    onServeModel: (path: String) -> Unit,
    viewModel: DownloadedFileDetailViewModel = hiltViewModel(),
    useViewModel: ModelUseViewModel = hiltViewModel(),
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

    val busy = uiState.isLoadingModel || uiState.isDeleting || uiState.isExporting
    Scaffold(
        contentWindowInsets = if (onBack == null) WindowInsets(0) else WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.model_kind_text), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack, enabled = !uiState.isDeleting) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (uiState.fileInfo != null) {
                        IconButton(onClick = { showDeleteDialog = true }, enabled = !busy) {
                            if (uiState.isDeleting) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.downloaded_detail_delete))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                windowInsets = if (onBack == null) WindowInsets(0) else TopAppBarDefaults.windowInsets,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                uiState.error != null ->
                    ErrorState(
                        message = uiState.error!!,
                        title = stringResource(R.string.downloaded_file_not_found_title),
                        onRetry = onBack ?: onDeleted,
                        retryLabel = stringResource(R.string.downloaded_file_go_back)
                    )
                uiState.fileInfo != null -> {
                    val totalRam = remember { runCatching { MemoryUtils.totalRamBytes(context) }.getOrDefault(0L) }
                    val use by remember(uiState.fileInfo!!.modelId) { useViewModel.text(uiState.fileInfo!!.modelId) }.collectAsStateWithLifecycle(ModelUse())
                    FileDetailContent(
                        use = use,
                        thinking = uiState.thinking,
                        photoReaderBytes = uiState.photoReaders.sumOf { it.sizeBytes },
                        parameters = uiState.parameters,
                        fileInfo = uiState.fileInfo!!,
                        isLoadingModel = uiState.isLoadingModel,
                        loadModelError = uiState.loadModelError,
                        isDeleting = uiState.isDeleting,
                        isExporting = uiState.isExporting,
                        ggufContextTokens = uiState.ggufContextTokens,
                        mmprojPresent = uiState.mmprojPresent,
                        onStartChat = { viewModel.onStartChat(onStartChat) },
                        onServeModel = onServeModel,
                        onExport = { exportLauncher.launch(null) },
                        onClearLoadError = viewModel::clearLoadError,
                        contextLoading = uiState.ggufMetaLoading,
                        totalRamBytes = totalRam,
                    )
                }
            }
        }
    }

    val shown = uiState.fileInfo
    if (showDeleteDialog && shown != null) DeleteModelDialog(
        friendlyModelName(shown),
        stringResource(R.string.library_delete_frees, Formatters.formatBytes(shown.sizeBytes + uiState.photoReaders.sumOf { it.sizeBytes }, LocalResources.current)) + " " + stringResource(R.string.library_delete_chats),
        { showDeleteDialog = false }
    ) {
        showDeleteDialog = false
        viewModel.onDelete { parentModelDeleted ->
            val message = if (parentModelDeleted) R.string.downloaded_model_deleted else R.string.downloaded_file_deleted
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            onDeleted()
        }
    }
    uiState.deleteError?.let { CannotDeleteDialog(it, viewModel::clearDeleteError) }
}

/**
 * A downloaded chat model: who made it and what it is, the facts that decide whether it runs,
 * then its actions. Deleting lives in the app bar so it is never pressed by accident.
 */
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
    onExport: () -> Unit,
    onClearLoadError: () -> Unit,
    adContent: @Composable (Boolean) -> Unit = { DownloadedTextDetailAd(it) },
    use: ModelUse = ModelUse(),
    thinking: Boolean = false,
    photoReaderBytes: Long = 0L,
    parameters: String? = null,
    contextLoading: Boolean = false,
    totalRamBytes: Long = 0L,
) {
    val name = fileInfo.fileName.substringAfterLast('/')
    val facts = remember(fileInfo) { downloadedTextFacts(fileInfo) }
    val fileUse = remember(fileInfo) { DownloadedTextFileUse.forFile(fileInfo) }
    val isProjector = fileUse.kind == DownloadedTextFileUse.Kind.PROJECTOR
    val isRunnable = fileUse.kind == DownloadedTextFileUse.Kind.CHAT
    val available = !isLoadingModel && !isDeleting && !isExporting
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val uri = LocalUriHandler.current
    val unknown = stringResource(R.string.downloaded_detail_unknown_value)

    DetailPage { part ->
        when (part) {
            DetailPart.HEAD -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DownloadedHeaderCard(
                    title = friendlyModelName(fileInfo),
                    subtitle = facts.repoLabel ?: stringResource(R.string.downloaded_detail_source_device),
                    leading = { TextModelLogo(facts.publisher, facts.title, 64.dp) },
                ) {
                    if (isProjector) DownloadedPill(stringResource(R.string.downloaded_file_projector_title))
                    else if (isRunnable) ModelKindChip(ModelKind.TEXT)
                    DownloadedPill(fileInfo.format.displayName)
                    if (fileInfo.isImported) DownloadedImportedBadge() else DownloadedStatusPill()
                }

                DownloadedStatsCard(listOf(
                    (if (fileInfo.sizeBytes > 0) Formatters.formatBytes(fileInfo.sizeBytes + photoReaderBytes, resources) else unknown) to
                        stringResource(R.string.downloaded_detail_on_device),
                    (facts.quantization ?: unknown) to stringResource(R.string.downloaded_detail_quantization),
                    (facts.parameters ?: parameters ?: unknown) to stringResource(R.string.downloaded_detail_parameters),
                ))

                if (isRunnable) {
                    Button(onClick = onStartChat, enabled = available, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        if (isLoadingModel) DownloadedWorking() else Icon(Icons.AutoMirrored.Outlined.Chat, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(if (isLoadingModel) R.string.downloaded_file_loading_model else R.string.downloaded_file_start_chat))
                    }
                } else {
                    Text(
                        if (isProjector) stringResource(R.string.downloaded_file_projector_error)
                        else stringResource(R.string.model_details_unsupported_format_body, name),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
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

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    fileUse.servePath?.let { path ->
                        OutlinedButton(onClick = { onServeModel(path) }, enabled = available,
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Icon(Icons.Outlined.Dns, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.server_serve_model), maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedButton(onClick = onExport, enabled = available, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        if (isExporting) DownloadedWorking() else Icon(Icons.Outlined.DriveFileMove, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (isExporting) R.string.downloaded_file_exporting else R.string.downloaded_file_export),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                facts.repoUrl?.let { url ->
                    OutlinedButton(onClick = { runCatching { uri.openUri(url) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.downloaded_detail_view_repo))
                    }
                }
            }
            DetailPart.FIT -> if (isRunnable) {
                DownloadedFitCard(
                    fit = downloadedTextFit(fileInfo.sizeBytes, totalRamBytes),
                    subtitle = stringResource(R.string.downloaded_detail_estimated),
                ) {
                    DownloadedRow(
                        stringResource(R.string.downloaded_detail_context),
                        when {
                            contextLoading -> stringResource(R.string.model_details_size_loading)
                            ggufContextTokens != null && ggufContextTokens > 0 ->
                                stringResource(R.string.chat_room_tokens_label, ggufContextTokens)
                            else -> stringResource(R.string.downloaded_detail_context_on_load)
                        },
                    )
                    DownloadedRow(
                        stringResource(R.string.downloaded_detail_vision),
                        when {
                            mmprojPresent -> stringResource(R.string.downloaded_detail_text_and_images)
                            fileInfo.format == ModelFormat.GGUF -> stringResource(R.string.downloaded_detail_text_only)
                            else -> stringResource(R.string.downloaded_detail_context_on_load)
                        },
                    )
                    DownloadedRow(stringResource(R.string.library_fact_thinking), stringResource(if (thinking) R.string.common_yes else R.string.common_no), divider = false)
                }
            }
            DetailPart.USE -> if (isRunnable) UseCard(use, pictures = false)
            DetailPart.AD -> adContent(available)
            DetailPart.INFO -> DownloadedSection(stringResource(R.string.downloaded_detail_info)) {
                DownloadedRow(stringResource(R.string.downloaded_detail_file_name), name, selectable = true)
                DownloadedRow(stringResource(R.string.downloaded_detail_format), fileInfo.format.displayName)
                if (photoReaderBytes > 0) DownloadedRow(stringResource(R.string.library_photo_reader), Formatters.formatBytes(photoReaderBytes, resources))
                remember(fileInfo) { downloadedAt(fileInfo) }?.let { DownloadedRow(stringResource(R.string.library_fact_downloaded), Formatters.formatEpoch(it, resources)) }
                DownloadedRow(
                    stringResource(R.string.downloaded_detail_source),
                    if (fileInfo.isImported) stringResource(R.string.downloaded_detail_source_device)
                    else stringResource(R.string.downloaded_detail_hugging_face),
                    divider = false,
                )
            }
            DetailPart.SOURCE -> DownloadedExpandableCard(
                Icons.Outlined.FolderOpen, stringResource(R.string.downloaded_detail_location), "${fileInfo.modelId}/$name",
            ) {
                DownloadedRow(stringResource(R.string.downloaded_file_model_id), fileInfo.modelId, selectable = true)
                fileInfo.localPath?.takeIf { it.isNotBlank() }?.let {
                    DownloadedRow(stringResource(R.string.downloaded_file_location), it, divider = false, selectable = true)
                }
            }
        }
    }
}

private fun downloadedAt(file: DownloadedModelFile): Long? =
    file.localPath?.let { File(it, file.fileName.substringAfterLast('/')).lastModified() }?.takeIf { it > 0 }

@Composable
private fun DownloadedTextDetailAd(eligible: Boolean) {
    NativeAdSlot(AdPlacement.DownloadedModel, eligible = eligible)
}
