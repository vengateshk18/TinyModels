package com.ai.tinymodels.feature.home

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.imagegen.ImageStudioEntryCard
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.withTabularFigures
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.usecase.model.DownloadState
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.domain.usecase.model.asActiveDownload
import com.ai.tinymodels.feature.home.model.HomeUiState
import com.ai.tinymodels.feature.home.model.RecommendedModel
import com.ai.tinymodels.feature.models.components.DownloadActions
import com.ai.tinymodels.feature.models.components.DownloadCancelDialog
import com.ai.tinymodels.feature.models.components.DownloadProgressLine

@Composable
internal fun FirstTimeHome(
    state: HomeUiState.FirstTime,
    downloadModel: RecommendedModel?,
    download: DownloadState?,
    onDownload: (RecommendedModel) -> Unit,
    onPauseDownload: (RecommendedModel) -> Unit,
    onResumeDownload: (RecommendedModel) -> Unit,
    onCancelDownload: (RecommendedModel) -> Unit,
    onOpenModelPage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onBrowseModels: () -> Unit,
    onImportModel: () -> Unit,
    modifier: Modifier = Modifier,
    onCreateImage: (() -> Unit)? = null
) {
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = downloadModel ?: state.modelOptions.firstOrNull {
        it.model.modelId == selection && it.fit == ModelFit.FITS
    }?.model ?: state.recommended

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.home_setup_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(R.string.home_setup_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        onCreateImage?.let { ImageStudioEntryCard(onClick = it) }

        CapabilityCard(state.device, state.freeStorageBytes)

        if (selected == null) {
            NoFitCard(state.modelOptions.first().fit)
        } else {
            key(selected.modelId) {
                RecommendedModelCard(
                    model = selected,
                    isRecommended = selected == state.recommended,
                    download = download,
                    canceling = downloadModel != null && download == null,
                    onDownload = onDownload,
                    onPauseDownload = onPauseDownload,
                    onResumeDownload = onResumeDownload,
                    onCancelDownload = onCancelDownload,
                    onOpenModelPage = onOpenModelPage,
                    onOpenSettings = onOpenSettings
                )
            }
        }

        SetupModelActions(onBrowseModels, onImportModel)

        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                stringResource(R.string.home_setup_compare),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            state.modelOptions.forEach { option ->
                ModelOptionRow(
                    option = option,
                    selected = option.model == selected,
                    recommended = option.model == state.recommended,
                    enabled = downloadModel == null && option.fit == ModelFit.FITS,
                    onSelect = { selection = option.model.modelId }
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun SetupModelActions(onBrowseModels: () -> Unit, onImportModel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2
    ) {
        SetupModelAction(
            label = stringResource(R.string.home_browse_all_models),
            icon = Icons.Filled.GridView,
            iconColor = colors.onSecondaryContainer,
            iconBackground = colors.secondaryContainer,
            onClick = onBrowseModels,
            modifier = Modifier.widthIn(min = 132.dp).weight(1f).fillMaxRowHeight()
        )
        SetupModelAction(
            label = stringResource(R.string.home_quick_import),
            icon = Icons.Filled.UploadFile,
            iconColor = colors.onTertiaryContainer,
            iconBackground = colors.tertiaryContainer,
            onClick = onImportModel,
            modifier = Modifier.widthIn(min = 132.dp).weight(1f).fillMaxRowHeight()
        )
    }
}

@Composable
private fun SetupModelAction(
    label: String,
    icon: ImageVector,
    iconColor: Color,
    iconBackground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Button },
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Box(
                    Modifier.size(34.dp).background(iconBackground, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(19.dp))
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp).align(Alignment.CenterVertically)
                )
            }
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ModelOptionRow(
    option: ModelOption,
    selected: Boolean,
    recommended: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit
) {
    val resources = LocalContext.current.resources
    val colors = MaterialTheme.colorScheme
    val fits = option.fit == ModelFit.FITS
    val shape = RoundedCornerShape(16.dp)
    val indicator = when {
        selected -> Icons.Filled.CheckCircle
        !fits -> Icons.Filled.Lock
        else -> Icons.Filled.RadioButtonUnchecked
    }
    val diagnosis = when {
        !fits -> option.fit.labelRes
        recommended -> R.string.home_setup_recommended
        option.model == RecommendedModels.GEMMA_E4B -> R.string.home_setup_quality
        else -> R.string.home_setup_fits_now
    }
    val emphasizedStatus = fits && (recommended || option.model == RecommendedModels.GEMMA_E4B)
    val (statusBackground, statusContent) = if (emphasizedStatus) {
        colors.secondaryContainer to colors.onSecondaryContainer
    } else {
        colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
            .border(1.dp, if (selected) colors.primary else colors.outlineVariant, shape)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.clearAndSetSemantics {}) {
            ModelAvatarBadge(option.model.modelId, size = 34.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(option.model.displayNameRes),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface
            )
            Text(
                Formatters.formatBytes(option.model.sizeBytes, resources),
                style = MaterialTheme.typography.labelSmall.withTabularFigures(),
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            )
            Text(
                stringResource(diagnosis),
                style = MaterialTheme.typography.labelSmall,
                color = statusContent,
                modifier = Modifier
                    .background(statusBackground, RoundedCornerShape(8.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
        Icon(
            indicator,
            contentDescription = null,
            tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun NoFitCard(fit: ModelFit) {
    val colors = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(stringResource(R.string.home_no_recommendation_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(fit.labelRes),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@get:StringRes
private val ModelFit.labelRes: Int
    get() = when (this) {
        ModelFit.FITS -> R.string.home_setup_fits
        ModelFit.NEEDS_RAM -> R.string.home_setup_needs_ram
        ModelFit.NEEDS_STORAGE -> R.string.home_setup_needs_storage
        ModelFit.NEEDS_RAM_AND_STORAGE -> R.string.home_setup_needs_both
        ModelFit.NEEDS_EXCELLENT_DEVICE -> R.string.home_setup_needs_excellent
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendedModelCard(
    model: RecommendedModel,
    isRecommended: Boolean,
    download: DownloadState?,
    canceling: Boolean,
    onDownload: (RecommendedModel) -> Unit,
    onPauseDownload: (RecommendedModel) -> Unit,
    onResumeDownload: (RecommendedModel) -> Unit,
    onCancelDownload: (RecommendedModel) -> Unit,
    onOpenModelPage: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val res = LocalContext.current.resources
    var showCancelDialog by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(
                    when {
                        canceling || download?.status?.let { it != DownloadStatus.IDLE } == true -> R.string.home_setup_download_title
                        isRecommended -> R.string.home_recommended_title
                        else -> R.string.home_setup_selected
                    }
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Memory,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.onSurface
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(model.displayNameRes),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                stringResource(
                    R.string.home_setup_model_meta,
                    Formatters.formatBytes(model.sizeBytes, res),
                    stringResource(if (model.format == ModelFormat.GGUF) R.string.model_format_gguf else R.string.model_format_litertlm)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (canceling) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.home_setup_canceling), style = MaterialTheme.typography.bodySmall)
                return@Column
            }

            val state = download ?: DownloadState()
            when (state.status) {
                DownloadStatus.IDLE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.primary)
                        Text(
                            stringResource(R.string.home_setup_fits),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onDownload(model) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.home_download_button, Formatters.formatBytes(model.sizeBytes, res)))
                    }
                }
                DownloadStatus.COMPLETED -> {
                    // State flips to Dashboard automatically; brief confirmation.
                    Text(
                        stringResource(R.string.home_downloaded_opening),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                else -> {
                    // Same progress + actions as the Downloads section: bytes,
                    // percentage, speed, ETA, Pause, Resume/Retry, Cancel.
                    val row = state.asActiveDownload(model.modelId, model.fileName)
                    DownloadProgressLine(
                        download = row,
                        trackColor = colors.onSurface.copy(alpha = 0.16f),
                        contentColor = colors.onSurface
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    DownloadActions(
                        download = row,
                        onPause = { onPauseDownload(model) },
                        onResume = { onResumeDownload(model) },
                        onCancelRequest = { showCancelDialog = true }
                    )
                    if (state.status == DownloadStatus.FAILED) {
                        // Gated repos never succeed on retry — offer the token
                        // shortcut instead of letting the user retry forever.
                        val isAuthError = state.error?.contains("401") == true ||
                            state.error?.contains("403") == true
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isAuthError) {
                                OutlinedButton(
                                    onClick = onOpenSettings
                                ) {
                                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.home_add_token))
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenModelPage(model.hfUrl) }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.home_model_page))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCancelDialog) {
        DownloadCancelDialog(
            onDismiss = { showCancelDialog = false },
            onConfirm = {
                showCancelDialog = false
                onCancelDownload(model)
            }
        )
    }
}
