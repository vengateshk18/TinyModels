package com.ai.tinymodels.feature.imagegen

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import com.ai.tinymodels.core.imagegen.ImageModelBadge
import com.ai.tinymodels.core.imagegen.ImageModelRecommendation
import com.ai.tinymodels.core.imagegen.ImageModelRecommender
import com.ai.tinymodels.core.imagegen.ImageModelSpeed
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.bottomSheetSafePadding
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelDownloadChoice
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.data.imagegen.ImageModelTransferIssue
import com.ai.tinymodels.domain.model.DeviceFitLevel
import com.ai.tinymodels.domain.usecase.model.FileSizeStatus
import com.ai.tinymodels.feature.models.screens.ModelDownloadFileCard
import com.ai.tinymodels.feature.models.screens.ModelDownloadFilesSection
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The studio's first page: the models already on this phone, each ready to use, then what this
 * phone can download, best match first, then what needs more memory.
 */
@Composable
internal fun StudioHub(
    vm: ImageGenerationViewModel,
    installed: List<String>?,
    selectedId: String?,
    onUse: (ImageModelManifest) -> Unit,
    onOpenStorage: (() -> Unit)? = null,
    compact: Boolean = false,
) {
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    val device = vm.device
    val resources = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val choices = remember(device?.totalRamMb) {
        ImageModelCatalog.downloadChoices(device?.totalRamMb ?: 0).associateBy { it.manifest.id }
    }
    val ranked = remember(device?.totalRamMb) { ImageModelRecommender.recommend(device?.totalRamMb ?: 0) }
    val catalogFits = device != null && device.nativeAvailable && ImageModelCatalog.entries.any { device.totalRamMb >= it.minRamMb }
    val mine = installed.orEmpty()
    val owned = ImageModelRecommender.recommend(
        device?.totalRamMb ?: 0, vm.installedManifests.filter { it.id in mine },
    )
    val groups = listOf(
        R.string.image_models_recommended to ranked.filter { it.manifest.id !in mine && it.fits },
        R.string.image_models_more_memory to ranked.filter { it.manifest.id !in mine && !it.fits },
    ).filter { it.second.isNotEmpty() }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(shape = RoundedCornerShape(28.dp), color = colors.surface, modifier = Modifier.studioEntrance()) {
            Column {
                // Short landscape screens keep the words and drop the art, so the models stay in view.
                if (!compact) StudioMotionHero(StudioMotionStage.Editing, Modifier.fillMaxWidth().height(132.dp))
                Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp, top = if (compact) 20.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.image_studio_hero_title), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.image_hub_subtitle), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                    if (device != null) {
                        StudioPill(
                            Icons.Outlined.Memory,
                            stringResource(
                                R.string.image_models_device,
                                Formatters.formatBytes(device.totalRamMb * MIB, resources),
                                Formatters.formatBytes(device.freeStorageBytes, resources),
                            ),
                        )
                    }
                }
            }
        }

        Text(stringResource(R.string.image_hub_yours), Modifier.semantics { heading() }.padding(start = 4.dp, top = 4.dp),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Column(
            Modifier.animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                installed == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                owned.isEmpty() -> HubEmptyCard()
                else -> owned.forEachIndexed { index, row ->
                    key(row.manifest.id) {
                        InstalledModelCard(
                            row = row,
                            chosen = row.manifest.id == selectedId,
                            enabled = !vm.busy,
                            onUse = { onUse(row.manifest) },
                            onDelete = { removeId = row.manifest.id },
                            modifier = Modifier.studioEntrance(index + 1),
                        )
                    }
                }
            }
        }
        when {
            device == null -> Unit
            !device.nativeAvailable -> StudioMessage(R.string.image_studio_unavailable, true)
            !catalogFits -> StudioMessage(R.string.image_studio_no_fit, true)
        }
        if (groups.isNotEmpty()) ModelDownloadFilesSection {
            Column(
                Modifier.animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                var order = owned.size + 1
                for ((title, rows) in groups) key(title) {
                    Text(stringResource(title), Modifier.semantics { heading() }.padding(top = 4.dp),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.primary)
                    for (row in rows) key(row.manifest.id) {
                        val model = row.manifest
                        val choice = choices[model.id]
                        val status by remember(model.id) { vm.observeDownload(model.id) }.collectAsStateWithLifecycle(null)
                        val fit = vm.fit(model, false, studioTransferBudget(status, managedDownload = choice != null))
                        StudioModelCard(
                            row = row,
                            showBadges = catalogFits,
                            modifier = Modifier.studioEntrance(order++),
                        ) {
                            if (catalogFits && fit != null && fit != ImageModelFit.READY) {
                                Text(
                                    stringResource(studioFitText(fit)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (fit.allowsTransfer) colors.onSurfaceVariant else colors.error,
                                )
                                if (fit == ImageModelFit.INSUFFICIENT_STORAGE && onOpenStorage != null) {
                                    TextButton(onClick = onOpenStorage, enabled = !vm.busy) {
                                        Text(stringResource(R.string.storage_manage))
                                    }
                                }
                            }
                            StudioFileCards(
                                vm, model, choice, status, fit,
                                installed = false,
                                open = { onUse(model) },
                                remove = null,
                            )
                        }
                    }
                }
            }
        }
        if (installed != null && catalogFits && !vm.busy && removeId == null &&
            groups.sumOf { it.second.size } >= 2
        ) {
            NativeAdSlot(AdPlacement.ImageModelList, verticalSpacing = 28.dp)
        }
    }
    vm.installedManifests.firstOrNull { it.id == removeId }?.let { model ->
        AlertDialog(
            onDismissRequest = { removeId = null },
            title = { Text(stringResource(R.string.image_downloads_remove, studioModelDisplayName(model))) },
            text = { Text(stringResource(R.string.image_downloads_remove_body)) },
            confirmButton = {
                TextButton(onClick = { removeId = null; vm.remove(model.id) }) {
                    Text(stringResource(R.string.common_delete), color = colors.error)
                }
            },
            dismissButton = { TextButton(onClick = { removeId = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@Composable
private fun HubEmptyCard() {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .6f)),
        modifier = Modifier.fillMaxWidth().studioEntrance(1),
    ) {
        Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(16.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                Icon(Icons.Outlined.Download, null, Modifier.padding(12.dp).size(26.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.image_hub_empty_title), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.image_hub_empty_body), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
    }
}

/** A model already on the phone: what it is, and one tap to create with it. */
@Composable
private fun InstalledModelCard(
    row: ImageModelRecommendation,
    chosen: Boolean,
    enabled: Boolean,
    onUse: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val model = row.manifest
    val resources = LocalResources.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onUse,
        enabled = enabled,
        interactionSource = interaction,
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = if (chosen) BorderStroke(1.5.dp, Brush.linearGradient(listOf(colors.primary, colors.tertiary)))
            else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .6f)),
        modifier = modifier.fillMaxWidth().studioPressScale(interaction, .98f),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioModelGlyph(model, size = 52.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(studioModelDisplayName(model), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    ImageModelCatalog.profile(model.id)?.let {
                        Text(stringResource(it.summaryRes), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioPill(
                    Icons.Outlined.Speed, stringResource(speedLabel(row.speed)),
                    emphasis = row.speed == ImageModelSpeed.FASTEST || row.speed == ImageModelSpeed.FAST,
                )
                StudioPill(Icons.Outlined.Layers, stepsLabel(model))
                StudioPill(Icons.Outlined.SdStorage, Formatters.formatBytes(model.files.sumOf { it.sizeBytes }, resources))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onUse, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.padding(end = 8.dp).size(18.dp))
                    Text(stringResource(R.string.image_hub_use))
                }
                OutlinedIconButton(onClick = onDelete, enabled = enabled, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.common_delete), tint = colors.error)
                }
            }
        }
    }
}

private const val MIB = 1024L * 1024L

/** One model: what it is, why it suits (or doesn't suit) this phone, then its file controls. */
@Composable
private fun StudioModelCard(
    row: ImageModelRecommendation,
    showBadges: Boolean,
    modifier: Modifier = Modifier,
    controls: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val model = row.manifest
    val resources = LocalResources.current
    val best = showBadges && ImageModelBadge.BEST_FOR_DEVICE in row.badges
    val profile = ImageModelCatalog.profile(model.id)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = if (best) BorderStroke(1.5.dp, Brush.linearGradient(listOf(colors.primary, colors.tertiary)))
            else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .6f)),
        tonalElevation = if (best) 2.dp else 0.dp,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioModelGlyph(model, muted = !row.fits)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(studioModelDisplayName(model), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    if (profile != null) {
                        Text(stringResource(profile.summaryRes), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                }
            }
            if (showBadges && row.badges.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.badges.sortedBy { it.ordinal }.forEach { StudioBadgeChip(it) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioPill(Icons.Outlined.SdStorage, Formatters.formatBytes(model.files.sumOf { it.sizeBytes }, resources))
                StudioPill(
                    Icons.Outlined.Memory,
                    stringResource(R.string.image_model_ram, Formatters.formatBytes(model.minRamMb * MIB, resources)),
                    warning = !row.fits,
                )
                StudioPill(
                    Icons.Outlined.Speed, stringResource(speedLabel(row.speed)),
                    emphasis = row.speed == ImageModelSpeed.FASTEST || row.speed == ImageModelSpeed.FAST,
                )
                StudioPill(Icons.Outlined.Layers, stepsLabel(model))
                if (!row.downloadable) StudioPill(Icons.Outlined.FileOpen, stringResource(R.string.image_model_import_only))
            }
            controls()
        }
    }
}

@StringRes
internal fun studioFitText(fit: ImageModelFit): Int = when (fit) {
    ImageModelFit.BACKEND_UNAVAILABLE -> R.string.image_studio_unavailable
    ImageModelFit.INSUFFICIENT_RAM -> R.string.image_studio_no_fit
    ImageModelFit.INSUFFICIENT_STORAGE -> R.string.image_studio_disk_fit
    ImageModelFit.LOW_HEADROOM -> R.string.image_studio_headroom
    ImageModelFit.TOO_HOT -> R.string.home_advisory_thermal_hot
    ImageModelFit.READY -> R.string.model_details_status_downloaded
}

@Composable
internal fun StudioFileCards(
    vm: ImageGenerationViewModel,
    model: ImageModelManifest,
    choice: ImageModelDownloadChoice?,
    status: ImageModelDownloadStatus?,
    fit: ImageModelFit?,
    installed: Boolean,
    open: () -> Unit,
    remove: (() -> Unit)?,
) {
    val id = model.id
    var confirmDownload by rememberSaveable(choice?.license?.id) { mutableStateOf(false) }
    var accepted by rememberSaveable(choice?.license?.id) { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable(id) { mutableStateOf(false) }
    // Total RAM blocks generation, not the download: re-check only storage, backend and heat here.
    val transferFit = if (fit == ImageModelFit.INSUFFICIENT_RAM) {
        vm.downloadFit(model, false, studioTransferBudget(status, managedDownload = choice != null))
    } else fit
    val fitAllowsDownload = !installed && choice != null && status != null && transferFit?.allowsTransfer == true
    val tap = studioDownloadTap(status?.phase, allowed = fitAllowsDownload && !vm.busy, termsAccepted = accepted)
    val start: () -> Unit = {
        if (choice != null) when (tap) {
            StudioDownloadTap.CONFIRM -> confirmDownload = true
            StudioDownloadTap.START -> vm.download(choice)
            StudioDownloadTap.NONE -> Unit
        }
    }
    val browser = LocalUriHandler.current
    var fallbackUrl by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val error = if (status?.phase == ImageModelDownloadPhase.FAILED) {
        stringResource(when (status.issue) {
            ImageModelTransferIssue.LOW_STORAGE -> R.string.image_studio_disk_fit
            ImageModelTransferIssue.INVALID_FILE -> R.string.image_studio_download_invalid
            ImageModelTransferIssue.LOW_RAM -> R.string.image_studio_no_fit
            ImageModelTransferIssue.LICENSE_REQUIRED -> R.string.image_studio_license_needed
            else -> R.string.image_downloads_failed
        })
    } else null
    val fitLevel = studioFileFit(fit)
    for ((index, file) in model.files.withIndex()) key(file.name) {
        val offset = model.files.take(index).sumOf { it.sizeBytes }
        val presentation = studioModelFileState(status, installed, file.sizeBytes, offset)
        val browserDownload = studioDirectModelLink(id, file).takeIf { choice == null && !installed }
        ModelDownloadFileCard(
            fileName = file.name,
            hasVisionSupport = false,
            state = presentation.row,
            fileSize = file.sizeBytes,
            sizeStatus = FileSizeStatus.KNOWN,
            isLoadable = fitLevel != DeviceFitLevel.TOO_LARGE,
            fitLevel = fitLevel,
            isRecommended = false,
            contextLength = null,
            error = error,
            onDownload = {
                if (browserDownload != null) {
                    fallbackUrl = if (runCatching { browser.openUri(browserDownload) }.isFailure) browserDownload else null
                } else start()
            },
            onPause = { vm.pauseDownload(id) },
            onResume = start,
            onDiscard = { confirmDiscard = true },
            onDownloadedClick = { if (!vm.busy && installed) open() },
            showTextModelMetadata = false,
            transferActionsEnabled = !vm.busy,
            canStartDownload = if (browserDownload != null) !vm.busy else tap != StudioDownloadTap.NONE,
            showDownloadControls = installed || browserDownload != null || choice != null,
            verificationLabel = if (presentation.verifying) stringResource(R.string.image_downloads_verifying) else null,
            showFileFit = installed || fit == ImageModelFit.READY || fit == ImageModelFit.INSUFFICIENT_RAM,
            footer = if (remove != null || fallbackUrl != null) ({
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    if (remove != null) TextButton(onClick = remove, enabled = !vm.busy) {
                        Text(stringResource(R.string.downloaded_file_delete), color = MaterialTheme.colorScheme.error)
                    }
                    fallbackUrl?.let { copyable ->
                        SelectionContainer {
                            Text(copyable, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }) else null,
            downloadLabel = if (browserDownload != null) stringResource(R.string.image_studio_direct_link) else null,
        )
    }
    if (confirmDownload && choice != null && fitAllowsDownload) {
        val bytes = model.files.sumOf { it.sizeBytes }
        val size = Formatter.formatFileSize(LocalContext.current, bytes)
        ImageDownloadConsentSheet(choice, size, onDismiss = { confirmDownload = false }) {
            confirmDownload = false
            if (tap != StudioDownloadTap.NONE) {
                accepted = true
                vm.download(choice)
            }
        }
    }
    if (confirmDiscard && !installed && status?.phase != ImageModelDownloadPhase.COMPLETE) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.downloads_cancel_title)) },
            text = { Text(stringResource(R.string.downloads_cancel_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; vm.cancelDownload(id) }, enabled = !vm.busy) {
                    Text(stringResource(R.string.downloads_cancel_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.downloads_cancel_keep)) }
            },
        )
    }
}

/** A license page in the download sheet; [load] returns its text, or blank when unreadable. */
internal data class ImageConsentDocument(val name: String, val key: String, val load: suspend () -> String)

/** The Image Studio download sheet for a tested model, with the license files shipped in the app. */
@Composable
internal fun ImageDownloadConsentSheet(
    choice: ImageModelDownloadChoice,
    size: String,
    onDismiss: () -> Unit,
    accept: () -> Unit,
) {
    val context = LocalContext.current
    ImageDownloadConsentSheet(
        title = studioModelDisplayName(choice.manifest),
        size = size,
        documents = choice.license.documents.map { document ->
            ImageConsentDocument(document.name, document.assetPath) {
                withContext(Dispatchers.IO) {
                    context.assets.open(document.assetPath).bufferedReader().use { it.readText() }
                }
            }
        },
        sourcePageUrl = choice.license.sourcePageUrl,
        onDismiss = onDismiss,
        accept = accept,
    )
}

/** The same sheet for any model: terms, one row per license page, then Agree and download. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageDownloadConsentSheet(
    title: String,
    size: String,
    documents: List<ImageConsentDocument>,
    sourcePageUrl: String,
    onDismiss: () -> Unit,
    accept: () -> Unit,
) {
    val browser = LocalUriHandler.current
    var documentKey by rememberSaveable(sourcePageUrl) { mutableStateOf<String?>(null) }
    val document = documents.firstOrNull { it.key == documentKey }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.bottomSheetTopSafePadding(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(Modifier.fillMaxWidth().bottomSheetSafePadding().padding(horizontal = 20.dp)) {
            if (document != null) {
                // This is a page of the same sheet, not another modal. Keep Back reachable
                // while the entire license scrolls, including on short landscape displays.
                TextButton(onClick = { documentKey = null }) { Text(stringResource(R.string.common_back)) }
            }
            key(document?.key) {
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .padding(top = 4.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = document?.name ?: title,
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (document != null) {
                        val terms by produceState<String?>(null, document.key) {
                            // Keep the read out of composition and make a load failure explicit.
                            value = try {
                                document.load()
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                ""
                            }
                        }
                        when {
                            terms == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            terms.isNullOrBlank() -> {
                                Text(stringResource(R.string.image_studio_license_unreadable))
                                TextButton(onClick = { runCatching { browser.openUri(sourcePageUrl) } }) {
                                    Text(stringResource(R.string.image_studio_source))
                                }
                            }
                            else -> SelectionContainer { Text(terms.orEmpty(), style = MaterialTheme.typography.bodyMedium) }
                        }
                    } else {
                        Text(
                            stringResource(R.string.image_studio_download_terms, size),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        for (term in documents) {
                            ImageLicenseRow(title = term.name, onClick = { documentKey = term.key })
                        }
                        Button(onClick = accept, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.image_studio_accept_download))
                        }
                        TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageLicenseRow(title: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val readLabel = stringResource(R.string.image_studio_read_license)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .clip(shape)
            .background(colors.surfaceContainerHighest)
            .border(1.dp, colors.outlineVariant, shape)
            .clickable(role = Role.Button, onClickLabel = readLabel, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).background(colors.secondaryContainer, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.FileOpen, contentDescription = null, tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            Text(readLabel, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun BenchmarkPanel(model: ImageModelManifest, vm: ImageGenerationViewModel) {
    val score by remember(model.id) { vm.benchmark(model.id) }.collectAsStateWithLifecycle(null)
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.image_studio_benchmark_help), style = MaterialTheme.typography.bodyMedium)
    Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainer) {
        Text("\u201C" + ImageGenerationViewModel.BENCHMARK_PROMPT + "\u201D", Modifier.fillMaxWidth().padding(14.dp),
            color = colors.primary, style = MaterialTheme.typography.bodyMedium)
    }
    AnimatedVisibility(score?.modelId == model.id, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        val result = score ?: return@AnimatedVisibility
        Surface(shape = RoundedCornerShape(16.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(studioModelDisplayName(model), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(result.createdAt)),
                    style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.image_studio_metrics,
                    result.loadMs / 1000.0, result.stepMs / 1000.0, result.totalMs / 1000.0, result.peakRamMb),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
