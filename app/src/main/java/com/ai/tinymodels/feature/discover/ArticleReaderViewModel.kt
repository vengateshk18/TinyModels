package com.ai.tinymodels.feature.discover

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.ArticleBlock
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverFeeds
import com.ai.tinymodels.data.discover.DiscoverSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a reader stopped in each saved blog article, and their preferred text size. */
@Singleton
internal class ArticleReadingPositions @Inject constructor(@ApplicationContext context: Context) {
    private val preferences by lazy { context.getSharedPreferences("discover_article_positions", Context.MODE_PRIVATE) }
    private val changes = MutableStateFlow(0)
    val updates: StateFlow<Int> = changes.asStateFlow()

    fun count(): Int = preferences.all.keys.count { it != TEXT_SCALE && !it.endsWith("#progress") }

    fun clearPositions() {
        val editor = preferences.edit()
        preferences.all.keys.filterNot { it == TEXT_SCALE }.forEach { editor.remove(it) }
        check(editor.commit())
        changes.update { it + 1 }
    }

    fun block(id: String): Int = preferences.getInt(id, 0)

    /** Progress through the article, or null before it was opened. */
    fun progress(id: String): Float? = preferences.getFloat("$id#progress", -1f).takeIf { it >= 0f }

    fun save(id: String, block: Int, progress: Float) {
        if (preferences.getInt(id, -1) == block && preferences.getFloat("$id#progress", -1f) == progress) return
        preferences.edit().putInt(id, block).putFloat("$id#progress", progress).apply()
        changes.update { it + 1 }
    }

    var textScale: Float
        get() = preferences.getFloat(TEXT_SCALE, 1f).coerceIn(MIN_ARTICLE_SCALE, MAX_ARTICLE_SCALE)
        set(value) { preferences.edit().putFloat(TEXT_SCALE, value).apply() }

    private companion object {
        const val TEXT_SCALE = "#text_scale"
    }
}

internal data class ArticleReaderState(
    val entry: DiscoverEntry? = null,
    val blocks: List<ArticleBlock> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
    val startBlock: Int = 0,
    val textScale: Float = 1f,
    /** Images downloaded for offline reading, from 0 to 1; null when no download is running. */
    val imageDownload: Float? = null,
    val imagesSaved: Boolean = false
) {
    val images: List<ArticleBlock.Image> get() = blocks.filterIsInstance<ArticleBlock.Image>()
}

@HiltViewModel
internal class ArticleReaderViewModel @Inject constructor(
    saved: SavedStateHandle,
    network: NetworkMonitor,
    private val repository: DiscoverSource,
    private val positions: ArticleReadingPositions
) : ViewModel() {
    val id: String = saved.get<String>("id").orEmpty()
    val online = network.isOnline
    private val _state = MutableStateFlow(ArticleReaderState(textScale = positions.textScale))
    val state = _state.asStateFlow()
    private var loadJob: Job? = null
    private var imageJob: Job? = null

    init { load() }

    fun load() {
        loadJob?.cancel()
        _state.update { it.copy(loading = true, failed = false) }
        loadJob = viewModelScope.launch {
            try {
                require(DiscoverFeeds.blogId("/blog/$id") == id)
                val entry = repository.find(DiscoverFeed.BLOG, id) ?: DiscoverEntry(id, "", "")
                val blocks = repository.articleBlocks(entry, online.value).orEmpty()
                val title = entry.title.ifBlank { blocks.firstNotNullOfOrNull { (it as? ArticleBlock.Heading)?.text }.orEmpty() }
                _state.update {
                    it.copy(entry = entry.copy(title = title), blocks = blocks, failed = blocks.isEmpty(),
                        startBlock = positions.block(id).coerceIn(0, (blocks.size - 1).coerceAtLeast(0)))
                }
                if (blocks.isNotEmpty()) checkSavedImages(blocks)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(failed = true) }
            } finally {
                _state.update { it.copy(loading = false) }
            }
        }
    }

    fun record(block: Int, progress: Float) = positions.save(id, block, progress)

    fun changeTextSize(steps: Int) {
        val scale = articleTextScale(_state.value.textScale, steps)
        positions.textScale = scale
        _state.update { it.copy(textScale = scale) }
    }

    suspend fun image(block: ArticleBlock.Image, target: Int = 1080): Bitmap? =
        repository.thumbnail(DiscoverEntry("image", "", "", thumbnail = block.url), online.value, target)

    /** Downloads every image so the whole article reads offline. */
    fun saveImages() {
        val images = _state.value.images
        if (images.isEmpty() || imageJob?.isActive == true) return
        imageJob = viewModelScope.launch {
            _state.update { it.copy(imageDownload = 0f) }
            var saved = 0
            try {
                images.forEachIndexed { index, image ->
                    if (image(image) != null) saved++
                    _state.update { it.copy(imageDownload = (index + 1f) / images.size) }
                }
                _state.update { it.copy(imagesSaved = saved == images.size) }
            } finally {
                _state.update { it.copy(imageDownload = null) }
            }
        }
    }

    private suspend fun checkSavedImages(blocks: List<ArticleBlock>) {
        val images = blocks.filterIsInstance<ArticleBlock.Image>()
        val allSaved = images.all {
            repository.thumbnail(DiscoverEntry("image", "", "", thumbnail = it.url), online = false, target = 64) != null
        }
        _state.update { it.copy(imagesSaved = allSaved) }
    }
}
