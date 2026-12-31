package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.TopAd
import androidx.compose.foundation.layout.Row
import java.io.File
import com.ai.tinymodels.feature.models.downloaded.PictureCover
import com.ai.tinymodels.feature.models.downloaded.UseCard
import com.ai.tinymodels.feature.models.downloaded.DetailPart
import com.ai.tinymodels.feature.models.downloaded.DetailPage
import com.ai.tinymodels.feature.models.downloaded.ModelUseViewModel
import com.ai.tinymodels.feature.models.downloaded.ModelUse
import com.ai.tinymodels.feature.models.downloaded.CannotDeleteDialog
import com.ai.tinymodels.feature.models.downloaded.DeleteModelDialog
import com.ai.tinymodels.core.ads.AdPlacement
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.ai.tinymodels.feature.web.LocalLinkOpener
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.DownloadedImportedBadge
import com.ai.tinymodels.core.ui.components.ErrorState
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip
import com.ai.tinymodels.feature.models.imageFamilyLabel
import com.ai.tinymodels.feature.models.imageGuidanceLabel
import com.ai.tinymodels.feature.models.imageLicenseLabel
import com.ai.tinymodels.feature.models.imageSamplerLabel
import com.ai.tinymodels.feature.models.screens.DownloadedExpandableCard
import com.ai.tinymodels.feature.models.screens.DownloadedFit
import com.ai.tinymodels.feature.models.screens.DownloadedFitCard
import com.ai.tinymodels.feature.models.screens.DownloadedHeaderCard
import com.ai.tinymodels.feature.models.screens.DownloadedPill
import com.ai.tinymodels.feature.models.screens.DownloadedRow
import com.ai.tinymodels.feature.models.screens.DownloadedSection
import com.ai.tinymodels.feature.models.screens.DownloadedStatsCard
import com.ai.tinymodels.feature.models.screens.DownloadedStatusPill
import com.ai.tinymodels.feature.models.screens.downloadedImageFacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadedImageModelDetailScreen(
    imageModelId: String,
    /** Null beside the list, where there is nothing to go back to. */
    onBack: (() -> Unit)?,
    onGenerate: (String) -> Unit,
    onDeleted: () -> Unit = { onBack?.invoke() },
    viewModel: DownloadedImageModelsViewModel = hiltViewModel(),
    useViewModel: ModelUseViewModel = hiltViewModel(),
) {
    val installed by viewModel.installed.collectAsStateWithLifecycle()
    val model = installed?.firstOrNull { it.id == imageModelId }
    val deleting = viewModel.deletingId == imageModelId
    val exporting = viewModel.exportingId == imageModelId
    var confirmRemoval by rememberSaveable(imageModelId) { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) viewModel.export(imageModelId, folder)
    }
    // The fit card is a hint; Image Studio checks RAM again right before it loads the model.
    val device by produceState<ImageDeviceSnapshot?>(null) {
        value = runCatching { withContext(Dispatchers.IO) { context.imageDeviceSnapshot() } }.getOrNull()
    }
    val use by remember(imageModelId) { useViewModel.picture(imageModelId) }.collectAsStateWithLifecycle(ModelUse() to emptyList())
    BackHandler(enabled = deleting || exporting) {}
    LaunchedEffect(viewModel.removedId) {
        if (viewModel.removedId == imageModelId) onDeleted()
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
        contentWindowInsets = if (onBack == null) WindowInsets(0) else WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.model_kind_image), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack, enabled = !deleting && !exporting) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (model != null) {
                        IconButton(onClick = { confirmRemoval = true }, enabled = !deleting && !exporting) {
                            if (deleting) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.downloaded_detail_delete))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                windowInsets = if (onBack == null) WindowInsets(0) else TopAppBarDefaults.windowInsets,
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
                    onRetry = onBack ?: onDeleted,
                    retryLabel = stringResource(R.string.downloaded_file_go_back),
                )
                else -> DownloadedImageModelDetailContent(
                    model = model,
                    exporting = exporting,
                    deleting = deleting,
                    onGenerate = { onGenerate(model.id) },
                    onExport = { picker.launch(null) },
                    onCancelExport = viewModel::cancelExport,
                    device = device,
                    use = use.first,
                    made = use.second,
                )
            }
        }
    }

    if (confirmRemoval && model != null) DeleteModelDialog(
        studioModelDisplayName(model.manifest),
        stringResource(R.string.library_delete_frees, Formatters.formatBytes(model.manifest.files.sumOf { it.sizeBytes }, resources)) + " " + stringResource(R.string.image_downloads_remove_body),
        { confirmRemoval = false }
    ) { confirmRemoval = false; viewModel.remove(model.id) }
    if (viewModel.removeFailed) CannotDeleteDialog(stringResource(R.string.image_downloads_remove_failed), viewModel::removeFailureShown)
}

/**
 * A downloaded image model: what it is, whether this phone runs it, the settings Image Studio
 * uses and where the file came from. Deleting lives in the app bar.
 */
@Composable
internal fun DownloadedImageModelDetailContent(
    model: ImageModel,
    exporting: Boolean,
    deleting: Boolean,
    onGenerate: () -> Unit,
    onExport: () -> Unit,
    onCancelExport: () -> Unit,
    device: ImageDeviceSnapshot? = null,
    use: ModelUse = ModelUse(),
    made: List<File> = emptyList(),
) {
    val resources = LocalResources.current
    val links = LocalLinkOpener.current
    val manifest = model.manifest
    val facts = remember(manifest) { downloadedImageFacts(manifest) }
    val enabled = !exporting && !deleting
    val unknown = stringResource(R.string.downloaded_detail_unknown_value)
    val fit = device?.let { ImageModelFitPolicy.evaluate(manifest, it, installed = true) }
    DetailPage { part ->
        when (part) {
            DetailPart.HEAD -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DownloadedHeaderCard(
                    title = studioModelDisplayName(manifest),
                    subtitle = facts.publisher?.let { stringResource(R.string.models_by_author, it) },
                    leading = { PictureCover(manifest, made.firstOrNull(), 64.dp) },
                ) {
                    ModelKindChip(ModelKind.IMAGE)
                    DownloadedPill(stringResource(R.string.model_format_gguf))
                    if (model.isImported) DownloadedImportedBadge() else DownloadedStatusPill()
                }

                DownloadedStatsCard(listOf(
                    Formatters.formatBytes(manifest.files.sumOf { it.sizeBytes }, resources) to
                        stringResource(R.string.downloaded_detail_on_device),
                    "${manifest.defaultWidth} × ${manifest.defaultHeight}" to stringResource(R.string.downloaded_detail_resolution),
                    (facts.quantization ?: unknown) to stringResource(R.string.downloaded_detail_quantization),
                ))

                Button(onClick = onGenerate, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(Icons.Outlined.Image, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.downloaded_detail_generate))
                }
                OutlinedButton(
                    onClick = onExport,
                    enabled = enabled && manifest.files.size == 1,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Outlined.DriveFileMove, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (exporting) R.string.downloaded_file_exporting else R.string.downloaded_file_export))
                }
                if (exporting) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = onCancelExport, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            }
            DetailPart.FIT -> DownloadedFitCard(
                fit = when (fit) {
                    null -> DownloadedFit.UNKNOWN
                    ImageModelFit.INSUFFICIENT_RAM, ImageModelFit.BACKEND_UNAVAILABLE -> DownloadedFit.TOO_LARGE
                    else -> DownloadedFit.FITS
                },
                // Temporary pressure (heat, free memory) is worth saying, but it does not make the phone unfit.
                subtitle = fit?.takeIf { it != ImageModelFit.READY }?.let { stringResource(studioFitText(it)) },
                footnote = stringResource(R.string.downloaded_detail_rechecked),
            ) {
                DownloadedRow(stringResource(R.string.downloaded_detail_recommended_ram), facts.recommendedRam)
                DownloadedRow(stringResource(R.string.downloaded_detail_storage), stringResource(R.string.downloaded_detail_installed))
            }
            DetailPart.USE -> UseCard(use, pictures = true) {
                if (made.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.library_made_with), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { made.forEach { PictureCover(manifest, it, 68.dp) } }
                }
            }
            DetailPart.AD -> TopAd(AdPlacement.DownloadedImageModel, eligible = enabled)
            DetailPart.INFO -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DownloadedSection(stringResource(R.string.models_image_settings_title)) {
                    DownloadedStatsCard(listOf(
                        manifest.defaultSteps.toString() to stringResource(R.string.models_image_settings_steps),
                        imageSamplerLabel(manifest.defaultSampler) to stringResource(R.string.models_image_settings_sampler),
                        imageGuidanceLabel(manifest.defaultGuidance) to stringResource(R.string.models_image_settings_guidance),
                    ))
                }

                DownloadedSection(stringResource(R.string.downloaded_detail_info)) {
                    DownloadedRow(stringResource(R.string.models_image_detail_family), imageFamilyLabel(manifest.family))
                    DownloadedRow(stringResource(R.string.downloaded_detail_file_name),
                        manifest.files.joinToString("\n") { it.name }, selectable = true)
                    DownloadedRow(stringResource(R.string.model_details_license), imageLicenseLabel(manifest.license), divider = false)
                }
            }
            DetailPart.SOURCE -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DownloadedExpandableCard(Icons.Outlined.Verified, stringResource(R.string.downloaded_detail_source_checksum), manifest.id) {
                    DownloadedRow(
                        stringResource(R.string.downloaded_detail_source),
                        facts.repo ?: stringResource(R.string.downloaded_detail_source_device),
                        selectable = true,
                    )
                    facts.shortRevision?.let { DownloadedRow(stringResource(R.string.model_details_revision), it) }
                    manifest.files.forEach { file ->
                        DownloadedRow(stringResource(R.string.downloaded_detail_sha256), file.sha256, divider = false, selectable = true)
                    }
                    facts.repoUrl?.let { url ->
                        TextButton(onClick = { links.open(url) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.models_image_view_on_hub))
                        }
                    }
                }
                NativeAdSlot(AdPlacement.DownloadedImageModel, eligible = enabled, verticalSpacing = 0.dp)
            }
        }
    }
}
