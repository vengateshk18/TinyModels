package com.ai.tinymodels.feature.discover

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal data class DiscoverReading(val pdf: PdfReadingPosition? = null)

/** Reading progress shown on a paper before it is opened. */
@HiltViewModel
internal class DiscoverReadingViewModel @Inject constructor(saved: SavedStateHandle, papers: PaperReadingPositions) : ViewModel() {
    private val id = saved.get<String>("id").orEmpty()

    val reading: StateFlow<DiscoverReading> = papers.updates.map { DiscoverReading(papers.position(id)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoverReading())
}
