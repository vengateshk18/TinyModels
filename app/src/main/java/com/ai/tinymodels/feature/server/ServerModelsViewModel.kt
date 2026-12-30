package com.ai.tinymodels.feature.server

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.data.addons.AddOnStore
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.core.inference.runtime.findVisionProjector
import com.ai.tinymodels.core.inference.ModelVisionSupport
import com.ai.tinymodels.BuildConfig
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFilePolicy
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import kotlinx.coroutines.launch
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
internal class ServerModelsViewModel @Inject constructor(
    repository: ModelRepository,
    private val settings: SettingsRepository,
    addOns: AddOnStore,
    imageModels: ImageModelRepository,
) : ViewModel() {
    /** What the downloads on this phone add to the server. The chat model adds the rest. */
    val extras: StateFlow<ServerAbilities> = combine(
        if (BuildConfig.IMAGE_STUDIO_PREVIEW) imageModels.observeModels().map { it.isNotEmpty() }.catch { emit(false) } else flowOf(false),
        addOns.observe(AddOn.NATURAL_VOICES), addOns.observe(AddOn.DOCUMENT_SEARCH)
    ) { images, voices, search ->
        ServerAbilities(images = images, voices = voices == AddOnState.Ready, search = search == AddOnState.Ready)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ServerAbilities())

    /** Minutes the next session may run; null until it is stopped. */
    val limit: StateFlow<Int?> = settings.settings.map { ServerLimit.clean(it.serverLimitMinutes) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setLimit(minutes: Int?) { viewModelScope.launch { settings.setServerLimit(ServerLimit.clean(minutes)) } }

    // null is the first Room read, distinct from a genuinely empty collection.
    val models: StateFlow<List<ServerModel>?> = repository.observeDownloadedFiles()
        .map { serverCatalog(it) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

internal fun serverCatalog(
    rows: List<DownloadedModelFile>,
    includePresentation: Boolean = true,
): List<ServerModel> =
    rows.mapNotNull { row ->
        val directory = row.localPath ?: return@mapNotNull null
        val name = row.fileName.substringAfterLast('/')
        if (row.status != FileDownloadStatus.DOWNLOADED ||
            !ModelFilePolicy.isRunnable(name) || name.isVisionProjectorFile() || ImageModelCatalog.withImportName(name) != null
        ) return@mapNotNull null
        val file = runCatching { File(directory, name).canonicalFile }.getOrNull() ?: return@mapNotNull null
        if (!file.isFile || !file.canRead() || file.length() == 0L) return@mapNotNull null
        ServerModel(file = row, path = file.absolutePath)
    }.distinctBy { it.path }.let { if (includePresentation) it.map(ServerModel::withDownloadedMetadata) else it }

/** Photos need a model that can see. Tools work with every model; whether one thinks is told by its name. */
internal fun ServerAbilities.with(model: ServerModel?): ServerAbilities {
    val file = File(model?.path ?: return this)
    return copy(
        photos = if (file.extension.equals("gguf", true)) findVisionProjector(file) != null else ModelVisionSupport.supportsVision(file),
        tools = true, thinking = thinksBeforeAnswering(model.file)
    )
}

internal fun thinksBeforeAnswering(file: DownloadedModelFile): Boolean = thinkingName.containsMatchIn(file.modelId + "/" + file.fileName)

private val thinkingName = Regex("thinking|reasoning|deepseek.?r1|qwen.?3|qwq|smollm3|gemma.?4|gpt.?oss|phi.?4.*reason", RegexOption.IGNORE_CASE)
