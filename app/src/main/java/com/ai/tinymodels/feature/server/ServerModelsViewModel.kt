package com.ai.tinymodels.feature.server

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFilePolicy
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.repository.ModelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class ServerModelsViewModel @Inject constructor(repository: ModelRepository) : ViewModel() {
    // null is the first Room read, distinct from a genuinely empty collection.
    val models: StateFlow<List<ServerModel>?> = repository.observeDownloadedFiles()
        .map { rows ->
            rows.mapNotNull { row ->
                val directory = row.localPath ?: return@mapNotNull null
                val name = row.fileName.substringAfterLast('/')
                if (row.status != FileDownloadStatus.DOWNLOADED ||
                    !ModelFilePolicy.isRunnable(name) || name.isVisionProjectorFile()
                ) return@mapNotNull null
                val file = File(directory, name)
                if (!file.isFile || !file.canRead() || file.length() == 0L) return@mapNotNull null
                ServerModel(
                    id = serverModelId(name),
                    name = row.modelId.substringAfterLast('/'),
                    path = file.absolutePath
                )
            }.distinctBy { it.path }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
