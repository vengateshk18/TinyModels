package com.ai.tinymodels.feature.home

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.domain.model.ChatSummary
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelDetails
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.domain.usecase.model.DownloadModelUseCase
import com.ai.tinymodels.domain.usecase.model.DownloadState
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.feature.home.model.DownloadedModelInfo
import com.ai.tinymodels.feature.home.model.HomeUiState
import com.ai.tinymodels.feature.home.model.LastChatSummary
import com.ai.tinymodels.feature.home.model.RecommendedModel
import com.ai.tinymodels.feature.home.model.StorageBreakdown
import com.ai.tinymodels.feature.home.model.UsageStats
import com.ai.tinymodels.feature.models.ModelImportProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.ZoneId
import javax.inject.Inject

private const val BYTES_PER_MIB = 1024L * 1024L

/**
 * ViewModel for the Home tab. Branches the UI into two states:
 *  - [HomeUiState.FirstTime] — no models downloaded yet (onboarding).
 *  - [HomeUiState.Dashboard] — at least one model downloaded (launchpad).
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelRepository: ModelRepository,
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val downloadUseCase: DownloadModelUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** Progress of the recommended-model download (FirstTime state only). */
    private val _recommendedDownload = MutableStateFlow<DownloadState?>(null)
    val recommendedDownload: StateFlow<DownloadState?> = _recommendedDownload.asStateFlow()
    private val _downloadModel = MutableStateFlow<RecommendedModel?>(null)
    val downloadModel: StateFlow<RecommendedModel?> = _downloadModel.asStateFlow()
    private var restoredOnboardingDownload = false

    /** The running recommended-download job, so Pause/Cancel can stop it. */
    private var recommendedDownloadJob: Job? = null

    /** True while the user has paused; suppresses the job's CANCELLED→IDLE echo. */
    private var recommendedPaused = false

    /** One-shot error surfaced as a snackbar, with friendly copy. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _importProgress = MutableStateFlow<ModelImportProgress?>(null)
    val importProgress: StateFlow<ModelImportProgress?> = _importProgress.asStateFlow()

    private val homeVisit = MutableStateFlow(0L)

    init {
        viewModelScope.launch(Dispatchers.Default) {
            combine(
                modelRepository.observeDownloadedModels().distinctUntilChanged(),
                modelRepository.observeDownloadedFiles().distinctUntilChanged(),
                chatRepository.observeChatSummaries().distinctUntilChanged(),
                settingsRepository.settings.map { it.webSearchEnabled }.distinctUntilChanged(),
                settingsRepository.observeLastUsedModelId().distinctUntilChanged(),
                ::DashboardInputs
            ).combine(homeVisit) { inputs, _ -> inputs }
                .collect { inputs -> refreshState(inputs) }
        }
    }

    fun onHomeResumed() {
        if (_uiState.value is HomeUiState.Dashboard) {
            homeVisit.value++
        }
    }

    private data class DashboardInputs(
        val models: List<DownloadedModel>,
        val files: List<DownloadedModelFile>,
        val chats: List<ChatSummary>,
        val webSearchAvailable: Boolean,
        val lastUsedModelId: String?
    )

    fun dismissError() {
        _error.value = null
    }

    /** Imports a model the user picked from system storage. */
    fun importModel(uri: android.net.Uri) {
        if (!_importProgress.compareAndSet(null, ModelImportProgress(0L, -1L))) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                when (modelRepository.importModel(uri) { copied, total ->
                    _importProgress.value = ModelImportProgress(copied, total)
                }) {
                    is AppResult.Success -> Unit
                    is AppResult.Error -> _error.value = context.getString(R.string.home_import_failed)
                }
            } finally {
                _importProgress.value = null
            }
        }
    }

    /** Starts (or observes) the download of the recommended model. */
    fun downloadRecommended(model: RecommendedModel, replace: Boolean = false) {
        val activeModel = _downloadModel.value
        if (activeModel != null && activeModel != model) return
        if (activeModel != null && _recommendedDownload.value == null) return // Cancel cleanup in progress.
        if (!replace && _recommendedDownload.value?.isDownloading == true) return
        _recommendedDownload.value = DownloadState(status = DownloadStatus.CHECKING_SIZE, totalBytes = model.sizeBytes)
        _downloadModel.value = model
        recommendedPaused = false
        recommendedDownloadJob?.cancel()
        recommendedDownloadJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                if (!replace) {
                    val existing = downloadUseCase.observeExistingFile(model.modelId, model.fileName)
                    if (existing != null) {
                        observeRecommendedDownload(model, existing, cancelCurrent = false)
                        return@launch
                    }
                }
                val details = ModelDetails(
                    id = model.modelId,
                    author = model.modelId.substringBefore('/'),
                    pipelineTag = "text-generation",
                    libraryName = model.libraryName,
                    tags = emptyList(),
                    downloads = null,
                    likes = null,
                    lastModified = null,
                    createdAt = null,
                    siblings = listOf(model.fileName),
                    usedStorage = null,
                    sha = null,
                    gated = "false",
                    disabled = false,
                    widgetPrompts = emptyList(),
                    baseModel = null
                )
                // Track the file from the first byte so a Pause survives leaving
                // Home: the worker marks the row PAUSED and Downloaded models can
                // resume it. A row is only promoted to "downloaded" on success.
                runCatching { modelRepository.preRegisterModel(details) }
                observeRecommendedDownload(
                    model,
                    downloadUseCase.executeFile(details, model.fileName, model.sizeBytes, replace),
                    cancelCurrent = false
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                handleRecommendedDownloadState(model, DownloadState(status = DownloadStatus.FAILED, error = t.message))
            }
        }
    }

    private fun observeRecommendedDownload(
        model: RecommendedModel,
        flow: Flow<DownloadState>,
        cancelCurrent: Boolean = true
    ) {
        recommendedPaused = false
        if (cancelCurrent) recommendedDownloadJob?.cancel()
        recommendedDownloadJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                flow.collect { state -> handleRecommendedDownloadState(model, state) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                handleRecommendedDownloadState(model, DownloadState(status = DownloadStatus.FAILED, error = t.message))
            }
        }
    }

    private suspend fun handleRecommendedDownloadState(model: RecommendedModel, state: DownloadState) {
        if (state.status == DownloadStatus.IDLE) {
            if (recommendedPaused) return
            val file = modelRepository.getModelFile(model.modelId, model.fileName)
            if (file?.status == FileDownloadStatus.PAUSED || file?.status == FileDownloadStatus.FAILED) {
                _recommendedDownload.value = stoppedDownload(model, file)
                return
            }
            // WorkManager can initially emit null while an enqueue is being committed.
            if (_recommendedDownload.value?.status == DownloadStatus.CHECKING_SIZE) return
            _downloadModel.value = null
        }
        _recommendedDownload.value = state
        if (state.status == DownloadStatus.FAILED) {
            _error.value = friendlyDownloadError(state.error)
        }
    }

    /**
     * Reattach or restore the recommended download after Home reloads. A live
     * WorkManager job is observed again; otherwise a PAUSED/FAILED DB row is
     * surfaced so the user can Resume/Retry instead of starting from zero.
     */
    private suspend fun restoreRecommendedDownloadIfNeeded() {
        if (restoredOnboardingDownload || _downloadModel.value != null) return
        restoredOnboardingDownload = true

        val active = downloadUseCase.observeActiveDownloads().first()
        for (model in RecommendedModels.resumable) {
            if (active.none { it.modelId == model.modelId && it.fileName == model.fileName }) continue
            val existing = downloadUseCase.observeExistingFile(model.modelId, model.fileName) ?: continue
            _recommendedDownload.value = DownloadState(status = DownloadStatus.CHECKING_SIZE, totalBytes = model.sizeBytes)
            _downloadModel.value = model
            observeRecommendedDownload(model, existing)
            return
        }

        val files = modelRepository.observeUnfinishedFiles().first()
        for (model in RecommendedModels.resumable) {
            val file = files.firstOrNull { it.modelId == model.modelId && it.fileName == model.fileName } ?: continue
            val restored = stoppedDownload(model, file)
            if (_downloadModel.value != null) return
            _recommendedDownload.value = restored
            _downloadModel.value = model
            return
        }
    }

    private suspend fun stoppedDownload(model: RecommendedModel, file: DownloadedModelFile): DownloadState {
        val partial = downloadUseCase.partialBytes(model.modelId, model.fileName)
        val total = file.sizeBytes.takeIf { it > 0L } ?: model.sizeBytes
        return DownloadState(
            status = if (file.status == FileDownloadStatus.FAILED) DownloadStatus.FAILED else DownloadStatus.PAUSED,
            progress = (partial.toFloat() / total).coerceIn(0f, 1f),
            downloadedBytes = partial,
            totalBytes = total,
            error = file.error
        )
    }

    /** Stops the recommended download, keeping the partial file for Resume. */
    fun pauseRecommendedDownload(model: RecommendedModel) {
        recommendedPaused = true
        val current = _recommendedDownload.value ?: DownloadState()
        downloadUseCase.cancelFile(model.modelId, model.fileName)
        _recommendedDownload.value = current.copy(
            status = DownloadStatus.PAUSED,
            bytesPerSecond = 0L
        )
        viewModelScope.launch(Dispatchers.IO) {
            modelRepository.updateFileStatus(
                model.modelId,
                model.fileName,
                FileDownloadStatus.PAUSED,
                sizeBytes = model.sizeBytes
            )
        }
    }

    /** Continues the recommended download from the bytes already on disk. */
    fun resumeRecommendedDownload(model: RecommendedModel) {
        downloadRecommended(model, replace = true)
    }

    /** Cancels the recommended-model download and deletes its partial bytes. */
    fun cancelRecommendedDownload(model: RecommendedModel) {
        recommendedPaused = false
        recommendedDownloadJob?.cancel()
        downloadUseCase.cancelFile(model.modelId, model.fileName)
        _recommendedDownload.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                discardRecommendedPartial(model)
                // The worker can write PAUSED while it exits. Hold this model's slot
                // through cleanup so a new attempt cannot be discarded here.
                delay(500)
                discardRecommendedPartial(model)
            } finally {
                _downloadModel.value = null
            }
        }
    }

    private suspend fun discardRecommendedPartial(model: RecommendedModel) {
        downloadUseCase.discardPartial(model.modelId, model.fileName)
        modelRepository.updateFileStatus(model.modelId, model.fileName, FileDownloadStatus.NOT_DOWNLOADED)
    }

    /**
     * Friendly copy for a failed recommended-model download. Worker errors keep
     * their specific reason (auth, storage) when present; otherwise fall back to
     * a connection-oriented message since these models are ungated.
     */
    private fun friendlyDownloadError(raw: String?): String {
        if (raw.isNullOrBlank()) {
            return context.getString(R.string.home_download_failed)
        }
        // Keep actionable auth/storage messages as-is.
        if (raw.contains("401") || raw.contains("403") || raw.contains("storage", ignoreCase = true)) {
            return raw
        }
        return context.getString(R.string.home_download_failed)
    }

    // ---- State assembly ----

    private suspend fun refreshState(inputs: DashboardInputs) {
        val storageStats = StatFs(context.filesDir.absolutePath)
        val blockSize = storageStats.blockSizeLong
        val freeStorageBytes = storageStats.availableBlocksLong * blockSize
        val totalStorageBytes = storageStats.blockCountLong * blockSize
        val device = collectDeviceInfo(freeStorageBytes, totalStorageBytes)

        if (inputs.models.isEmpty()) {
            if (_recommendedDownload.value?.status == DownloadStatus.COMPLETED) {
                recommendedDownloadJob?.cancel()
                _recommendedDownload.value = null
                _downloadModel.value = null
            }
            val options = RecommendedModels.optionsForDevice(
                capability = device.aiCapabilityLevel,
                availableRamForAiMb = device.availableRamMb,
                freeStorageBytes = freeStorageBytes
            )
            val recommended = RecommendedModels.defaultModel(device.aiCapabilityLevel, options)
            restoreRecommendedDownloadIfNeeded()
            _uiState.value = HomeUiState.FirstTime(
                device = device.copy(
                    recommendedMaxParams = recommended?.parameterCountLabel ?: "-"
                ),
                recommended = recommended,
                freeStorageBytes = freeStorageBytes,
                modelOptions = options
            )
            return
        }

        // ---- Dashboard ----
        restoredOnboardingDownload = false
        // "Your models", newest first — needed both for the launch card and
        // the model list, so it is assembled before the launch card.
        val lastUsedModelId = inputs.lastUsedModelId
        val filesByModel = inputs.files.groupBy { it.modelId }
        val installed = inputs.models.sortedByDescending { it.downloadedAt }
        val models = installed
            .map { m ->
                val files = filesByModel[m.modelId].orEmpty()
                // For imported models (author == "imported"), use the first file's
                // filename without extension as the display name. For HF models,
                // use the model name (part after the last '/').
                val displayName = if (m.author == "imported") {
                    files.firstOrNull()?.fileName?.modelFileDisplayName()
                        ?: m.modelId.replace('/', '_')
                } else {
                    m.modelId.substringAfterLast('/')
                }
                DownloadedModelInfo(
                    modelId = m.modelId,
                    displayName = displayName,
                    sizeBytes = files.sumOf { it.sizeBytes },
                    fileCount = files.size,
                    downloadedAt = m.downloadedAt,
                    isLastUsed = m.modelId == lastUsedModelId,
                    format = files.firstOrNull()?.format ?: ModelFormat.LITERTLM
                )
            }

        // Fresh-install flow: no chat has been opened yet, so nothing is
        // "last used". Point the launchpad at the newest downloaded model —
        // that is what the first card must offer to start a chat with.
        val lastUsedModel = installed.firstOrNull { it.modelId == lastUsedModelId } ?: installed.firstOrNull()
        val lastUsedFileName = lastUsedModel?.let {
            modelRepository.getDownloadedFileForModel(it.modelId)?.fileName
        }

        val lastChat = inputs.chats.maxByOrNull { it.updatedAt }?.let { chat ->
            LastChatSummary(
                id = chat.id,
                title = chat.title,
                updatedAt = chat.updatedAt,
                modelId = chat.modelId,
                preview = chat.lastMessagePreview.orEmpty()
            )
        }

        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val weekEndDate = WeekBuckets.endDate(now, zone)
        val weekActivity = WeekBuckets.activity(
            entries = chatRepository.activitySince(WeekBuckets.startOfWindow(weekEndDate, zone)),
            now = now,
            zone = zone
        )
        val favoriteModelId = chatRepository.favoriteModelId()
        val usage = UsageStats(
            totalChats = chatRepository.totalChats(),
            totalTokens = chatRepository.totalTokensGenerated(),
            modelsTried = chatRepository.modelsTried(),
            totalMessages = chatRepository.totalMessages(),
            weekEndDate = weekEndDate,
            weekActivity = weekActivity,
            streakDays = Streak.current(weekActivity.map { it.messagesSent }),
            compactionsRun = chatRepository.totalCompactions(),
            webSearchChats = chatRepository.webSearchChats(),
            favoriteModel = favoriteModelId?.substringAfterLast('/'),
            favoriteModelId = favoriteModelId
        )

        val storage = StorageBreakdown(
            modelBytes = inputs.files.sumOf { it.sizeBytes },
            freeBytes = freeStorageBytes,
            totalBytes = totalStorageBytes
        )

        _uiState.value = HomeUiState.Dashboard(
            device = device,
            lastUsedModel = lastUsedModel,
            lastUsedFileName = lastUsedFileName,
            lastChat = lastChat,
            usage = usage,
            storage = storage,
            tokensPerSecond = chatRepository.getLastSessionTokensPerSecond(),
            models = models,
            webSearchAvailable = inputs.webSearchAvailable,
            modelPickerFiles = inputs.files.filterNot { it.fileName.isVisionProjectorFile() }
        )
    }

    private fun collectDeviceInfo(freeStorageBytes: Long, totalStorageBytes: Long): DeviceInfoState {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalRamMb = mi.totalMem / BYTES_PER_MIB
        val availableRamMb = mi.availMem / BYTES_PER_MIB
        val freeStorageMb = freeStorageBytes / BYTES_PER_MIB
        val totalStorageMb = totalStorageBytes / BYTES_PER_MIB

        val cpuCores = Runtime.getRuntime().availableProcessors()
        val arch = Build.SUPPORTED_ABIS?.firstOrNull() ?: "unknown"
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
        val availableRamForAiMb = availableRamMb

        val capability = AiCapabilityClassifier.classify(totalRamMb)

        return DeviceInfoState(
            deviceName = deviceName,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            freeStorageMb = freeStorageMb,
            usedStorageMb = (totalStorageMb - freeStorageMb).coerceAtLeast(0L),
            cpuCores = cpuCores,
            arch = arch,
            aiCapabilityLevel = capability,
            recommendedMaxParams = "",
            availableRamForAiMb = availableRamForAiMb
        )
    }

}
