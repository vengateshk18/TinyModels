package com.ai.tinymodels.feature.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelDownloadChoice
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.domain.usecase.model.DownloadState
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.feature.imagegen.imageDeviceSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Downloads of all tested image models. [activeId] is the one Home shows, until it is finished or cancelled. */
internal data class HomeImageDownloads(private val states: Map<String, DownloadState> = emptyMap()) {
    val activeId: String? = states.entries.firstOrNull { it.value.status != DownloadStatus.IDLE && it.value.status != DownloadStatus.COMPLETED }?.key
    fun of(id: String): DownloadState = states[id] ?: DownloadState()
}

/** Which image model suits this phone. It only reads the phone and downloads files; it never loads a model. */
@HiltViewModel
internal class HomeImageViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: ImageModelRepository,
    dispatchers: DispatcherProvider
) : ViewModel() {
    private val installed = repository.observeModels().map { rows -> rows.mapTo(mutableSetOf()) { it.id } as Set<String> }.catch { emit(emptySet()) }

    val models = installed.map { homeImageModels(context.imageDeviceSnapshot(), it) }.flowOn(dispatchers.io)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val downloads = combine(installed, combine(ImageModelCatalog.entries.map { model -> repository.observeDownloadStatus(model.id).map { model.id to it } }) { it.toMap() }) { here, all ->
        HomeImageDownloads(all.mapValues { (id, status) -> status.asDownloadState(id in here) })
    }.catch { emit(HomeImageDownloads()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeImageDownloads())

    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()

    /** With the licence that has to be accepted first. */
    fun choice(id: String): ImageModelDownloadChoice? = ImageModelCatalog.downloadChoices(0).firstOrNull { it.manifest.id == id }

    fun download(choice: ImageModelDownloadChoice) = act { repository.download(choice.manifest.id, choice.license.id) }
    fun pause(id: String) = act { repository.pauseDownload(id) }
    fun cancel(id: String) = act { repository.cancelDownload(id) }
    fun errorShown() { _failed.value = false }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _failed.value = true
            }
        }
    }
}
