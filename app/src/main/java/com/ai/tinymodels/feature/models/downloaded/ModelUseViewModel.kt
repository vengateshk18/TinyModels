package com.ai.tinymodels.feature.models.downloaded

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.domain.repository.ChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What a model page tells about the use of its model, and the control of helper models. */
@HiltViewModel
internal class ModelUseViewModel @Inject constructor(
    chats: ChatRepository, private val pictures: GeneratedImageRepository, private val essentials: EssentialModels
) : ViewModel() {
    private val texts = chats.observeSavedReplies().map(::textModelUse).catch { emit(emptyMap()) }.flowOn(Dispatchers.IO)

    fun text(modelId: String): Flow<ModelUse> = texts.map { it[modelId] ?: ModelUse() }

    /** The use and the newest pictures of an image model. */
    fun picture(id: String): Flow<Pair<ModelUse, List<File>>> = combine(pictures.observeAll(), pictures.observeBenchmark(id)) { all, test ->
        val made = all.filter { it.modelId == id }.sortedByDescending { it.createdAt }
        ModelUse(made.firstOrNull()?.createdAt, made.size, test?.totalMs?.takeIf { it > 0 }?.let { 1000f / it }) to made.take(4).map { it.file }
    }.catch { emit(ModelUse() to emptyList()) }.flowOn(Dispatchers.IO)

    fun state(which: Essential): Flow<AddOnState> { essentials.refresh(); return essentials.observe(which) }
    fun download(which: Essential) = act { essentials.download(which) }
    fun pause(which: Essential) = act { essentials.pause(which) }
    fun discard(which: Essential) = act { essentials.discard(which) }
    fun remove(which: Essential) = act { essentials.remove(which) }

    private fun act(block: suspend () -> Unit) { viewModelScope.launch(Dispatchers.IO) { runCatching { block() } } }
}
