package com.ai.tinymodels.feature.imagegen

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.components.ModelKind
import com.ai.tinymodels.core.ui.components.ModelKindChip
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.ui.components.DownloadedImportedBadge
import com.ai.tinymodels.core.imagegen.ImageModelRecommender
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
internal class DownloadedImageModelsViewModel @Inject constructor(
    private val repository: ImageModelRepository,
) : ViewModel() {
    val installed = repository.observeModels()
        .catch { loadFailed = true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val transfers = combine(ImageModelCatalog.entries.map { model ->
        repository.observeDownloadStatus(model.id).map { model to it }
    }) { rows -> rows.toList() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var loadFailed by mutableStateOf(false)
        private set
    var deletingId by mutableStateOf<String?>(null)
        private set
    var removeFailed by mutableStateOf(false)
        private set

    var exportingId by mutableStateOf<String?>(null)
        private set
    var exportResult by mutableStateOf<Boolean?>(null)
        private set
    var removedId by mutableStateOf<String?>(null)
        private set

    private var exportJob: Job? = null
    fun cancelExport() { exportJob?.cancel() }
    fun consumeExportResult() { exportResult = null }

    fun export(id: String, destination: Uri) {
        if (exportingId != null || deletingId != null) return
        exportingId = id
        exportResult = null
        exportJob = viewModelScope.launch {
            try {
                repository.exportModel(id, destination)
                exportResult = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                exportResult = false
            } finally {
                exportingId = null
            }
        }
    }

    fun remove(id: String) {
        if (deletingId != null || exportingId != null) return
        deletingId = id
        removeFailed = false
        viewModelScope.launch {
            try {
                repository.delete(id)
                removedId = id
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                removeFailed = true
            } finally {
                deletingId = null
            }
        }
    }
}

@Composable
internal fun DownloadedImageModelsSection(
    installed: List<ImageModel>?,
    transfers: List<Pair<ImageModelManifest, ImageModelDownloadStatus>>,
    loadFailed: Boolean,
    onManage: (() -> Unit)?,
    onImageModelClick: (String) -> Unit,
) {
    val files = installed.orEmpty()
    val active = transfers.filter { (model, status) ->
        files.none { it.id == model.id } && status.phase != ImageModelDownloadPhase.IDLE &&
            status.phase != ImageModelDownloadPhase.COMPLETE
    }
    val resources = LocalResources.current
    val colors = MaterialTheme.colorScheme

    Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoAwesome, null, Modifier.size(24.dp), tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.image_entry_models),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    val bytes = files.sumOf { model -> model.manifest.files.sumOf { it.sizeBytes } }
                    Text(
                        stringResource(R.string.downloaded_image_models_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        if (files.isEmpty()) stringResource(R.string.image_downloads_local_hint)
                        else stringResource(R.string.image_downloads_storage, Formatters.formatBytes(bytes, resources)),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }

            }
            if (loadFailed) {
                Text(
                    stringResource(R.string.image_downloads_load_failed),
                    color = colors.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else if (installed == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            files.forEach { model ->
                DownloadedImageModelRow(model) { onImageModelClick(model.id) }
            }
            active.forEach { (model, status) ->
                HorizontalDivider(color = colors.outlineVariant)
                ImageDownloadSummary(model, status)
            }
            if (onManage != null) {
                if (files.isEmpty()) {
                    FilledTonalButton(onClick = onManage) {
                        Text(stringResource(if (active.isEmpty()) R.string.image_downloads_find else R.string.image_downloads_manage))
                    }
                } else {
                    TextButton(onClick = onManage) { Text(stringResource(R.string.image_downloads_manage)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadedImageModelRow(model: ImageModel, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.primaryContainer.copy(alpha = 0.24f),
    ) {
        Row(
            Modifier.heightIn(min = 64.dp).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StudioModelGlyph(model.manifest, size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(studioModelDisplayName(model.manifest), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModelKindChip(ModelKind.IMAGE)
                    if (model.isImported) DownloadedImportedBadge()
                }
                Text(
                    Formatters.formatBytes(model.manifest.files.sumOf { it.sizeBytes }, resources) + " · " +
                        stringResource(speedLabel(ImageModelRecommender.speed(model.manifest))),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ImageDownloadSummary(model: ImageModelManifest, status: ImageModelDownloadStatus) {
    val phaseLabel = when (status.phase) {
        ImageModelDownloadPhase.IDLE, ImageModelDownloadPhase.QUEUED -> R.string.image_downloads_waiting
        ImageModelDownloadPhase.DOWNLOADING -> R.string.image_downloads_downloading
        ImageModelDownloadPhase.VERIFYING -> R.string.image_downloads_verifying
        ImageModelDownloadPhase.PAUSED -> R.string.image_downloads_paused
        ImageModelDownloadPhase.COMPLETE -> R.string.image_downloads_verified
        ImageModelDownloadPhase.FAILED -> R.string.image_downloads_failed
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(studioModelDisplayName(model), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(phaseLabel),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (status.phase) {
            ImageModelDownloadPhase.VERIFYING -> LinearProgressIndicator(Modifier.fillMaxWidth())
            ImageModelDownloadPhase.DOWNLOADING, ImageModelDownloadPhase.PAUSED -> {
                val ratio = (status.downloadedBytes.toDouble() / status.totalBytes.coerceAtLeast(1)).toFloat()
                LinearProgressIndicator(progress = { ratio.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
            else -> Unit
        }
    }
}
