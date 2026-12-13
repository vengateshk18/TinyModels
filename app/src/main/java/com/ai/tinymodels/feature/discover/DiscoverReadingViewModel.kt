package com.ai.tinymodels.feature.discover

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverSource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal data class DiscoverReading(
    val pdf: PdfReadingPosition? = null,
    val articleProgress: Float? = null,
    val articleOffline: Boolean = false
)

/** Reading progress shown on a paper or post before it is opened. */
@HiltViewModel
internal class DiscoverReadingViewModel @Inject constructor(
    saved: SavedStateHandle,
    papers: PaperReadingPositions,
    articles: ArticleReadingPositions,
    source: DiscoverSource
) : ViewModel() {
    private val feed = DiscoverFeed.restore(saved.get<String>("feed"))
    private val id = saved.get<String>("id").orEmpty()

    val reading: StateFlow<DiscoverReading> = when (feed) {
        DiscoverFeed.PAPERS -> papers.updates.map { DiscoverReading(pdf = papers.position(id)) }
        DiscoverFeed.BLOG -> articles.updates.map {
            DiscoverReading(articleProgress = articles.progress(id), articleOffline = source.hasOfflineArticle(id))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoverReading())
}
