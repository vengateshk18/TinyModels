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

    fun removeFailureShown() { removeFailed = false }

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
