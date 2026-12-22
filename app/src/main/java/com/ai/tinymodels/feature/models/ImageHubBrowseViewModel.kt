package com.ai.tinymodels.feature.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.data.imagegen.hub.HubImageDetails
import com.ai.tinymodels.data.imagegen.hub.HubImageRepository
import com.ai.tinymodels.data.imagegen.hub.HubImageSort
import com.ai.tinymodels.data.imagegen.hub.HubImageFile
import com.ai.tinymodels.data.imagegen.hub.HubImageLicense
import com.ai.tinymodels.core.imagegen.ImageModelDownloadChoice
import com.ai.tinymodels.core.imagegen.ImageSafetyWeights
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.feature.imagegen.ImageDeviceSnapshot
import com.ai.tinymodels.feature.imagegen.imageDeviceSnapshot
import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ImageHubBrowseState(
    val rows: List<HubImageDetails> = emptyList(),
    val next: Int? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val offline: Boolean = false,
)

@HiltViewModel
internal class ImageHubBrowseViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: HubImageRepository,
    private val models: ImageModelRepository,
    private val dispatchers: com.ai.tinymodels.core.common.DispatcherProvider,
) : ViewModel() {
    private val _hubState = MutableStateFlow(ImageHubBrowseState())
    val hubState = _hubState.asStateFlow()
    private val _installed = MutableStateFlow<Set<String>?>(null)
    val installed = _installed.asStateFlow()
    private val _installedFailed = MutableStateFlow(false)
    val installedFailed = _installedFailed.asStateFlow()
    private val _device = MutableStateFlow<ImageDeviceSnapshot?>(null)
    val device = _device.asStateFlow()
    private val _needsSafetyWeights = MutableStateFlow<Boolean?>(null)
    val needsSafetyWeights = _needsSafetyWeights.asStateFlow()
    val totalRamMb = (MemoryUtils.totalRamBytes(context) / (1024 * 1024)).toInt()
    private val _catalogStats = MutableStateFlow<Map<String, com.ai.tinymodels.data.imagegen.hub.HubImageRepo>>(emptyMap())
    val catalogStats = _catalogStats.asStateFlow()

    /** Downloads and likes for the tested models; the list shows them once they arrive. */
    fun loadCatalogStats() {
        viewModelScope.launch {
            val repos = com.ai.tinymodels.core.imagegen.ImageModelCatalog.entries.mapNotNull(::imageCatalogRepo).distinct()
            try {
                val stats = hub.stats(repos)
                if (stats.isNotEmpty()) _catalogStats.value = _catalogStats.value + stats
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Stats are decoration; the tested list works without them.
            }
        }
    }

    private var query: String? = null
    private var sort: HubImageSort = HubImageSort.DOWNLOADS
    private var request: Job? = null
    private var installedRequest: Job? = null

    init {
        observeInstalled()
        loadCatalogStats()
        viewModelScope.launch {
            _device.value = withContext(dispatchers.io) { context.imageDeviceSnapshot() }
        }
    }

    fun checkSafetyWeights() {
        viewModelScope.launch {
            _needsSafetyWeights.value = withContext(dispatchers.io) { !ImageSafetyWeights.isVerified(context) }
        }
    }

    suspend fun details(id: String) = hub.details(id)
    suspend fun license(file: HubImageFile) = hub.license(file)
    fun observeDownload(id: String) = models.observeDownloadStatus(id)
    suspend fun schedule(choice: ImageModelDownloadChoice) = models.download(choice.manifest.id, choice.license.id)
    suspend fun schedule(file: HubImageFile, license: HubImageLicense) {
        val entity = file.toEntity(license)
        val acceptance = models.registerHubManifest(entity)
        models.download(entity.id, acceptance)
    }
    suspend fun pause(id: String) = models.pauseDownload(id)
    suspend fun discard(id: String) = models.cancelDownload(id)

    fun observeInstalled() {
        installedRequest?.cancel()
        _installedFailed.value = false
        installedRequest = viewModelScope.launch {
            models.observeModels().catch {
                _installedFailed.value = true
                _installed.value = null
            }.collect { entries -> _installed.value = entries.mapTo(mutableSetOf()) { it.id } }
        }
    }

    fun update(rawQuery: String, newSort: HubImageSort) {
        if (!BuildConfig.IMAGE_HUB_BROWSE) return
        val term = rawQuery.trim()
        if (term == query && sort == newSort) return
        request?.cancel()
        query = term
        sort = newSort
        _hubState.value = ImageHubBrowseState(loading = true)
        request = viewModelScope.launch {
            if (term.isNotEmpty()) delay(500)
            load(term, newSort, 0)
        }
    }

    fun loadMore() {
        val current = _hubState.value
        val term = query ?: return
        if (current.loading || (!current.failed && current.next == null)) return
        val offset = current.next ?: 0
        val requestedSort = sort
        _hubState.value = current.copy(loading = true, failed = false, offline = false)
        request = viewModelScope.launch { load(term, requestedSort, offset) }
    }

    private suspend fun load(term: String, order: HubImageSort, offset: Int) {
        try {
            val page = hub.list(term, offset, order)
            coroutineContext.ensureActive()
            if (term != query || order != sort) return
            val old = _hubState.value
            _hubState.value = ImageHubBrowseState((old.rows + page.items).distinctBy { it.repo.id }, page.nextOffset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            coroutineContext.ensureActive()
            if (term != query || order != sort) return
            val offline = com.ai.tinymodels.core.network.NetworkErrorMapper.toAppError(error) is
                com.ai.tinymodels.core.common.AppError.NoConnection
            _hubState.value = _hubState.value.copy(loading = false, failed = true, offline = offline)
        }
    }
}
