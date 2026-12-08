package com.ai.tinymodels.feature.discover

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverPage
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.PaperEdition
import com.ai.tinymodels.data.discover.PaperResources
import java.time.LocalDate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {
    private val paper = DiscoverEntry("2601.00001", "Paper", "", takeaway = "A takeaway")
    private val repository = mockk<DiscoverSource>(relaxed = true)
    private val connectivity = object : NetworkMonitor {
        override val isOnline = MutableStateFlow(false)
    }

    @Test
    fun `invalid restored tab falls back to papers and preserves the offline reading window`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val saved = SavedStateHandle(mapOf("discover_feed" to "PAPER", "visible_PAPERS" to 60, "paperQuery" to "edge"))
        coEvery { repository.cached(DiscoverFeed.PAPERS) } returns DiscoverPage(listOf(paper))
        val vm = DiscoverViewModel(repository, connectivity, saved)
        try {
            runCurrent()
            assertEquals(DiscoverFeed.PAPERS, vm.ui.value.feed)
            assertEquals("edge", vm.ui.value.query)
            assertEquals(60, vm.ui.value.feeds.getValue(DiscoverFeed.PAPERS).visible)
            assertEquals(listOf(paper), vm.ui.value.feeds.getValue(DiscoverFeed.PAPERS).page?.entries)
            coVerify(exactly = 0) { repository.fetch(any(), any()) }
        } finally { stop(vm) }
    }

    @Test
    fun `changing dated editions cancels the previous network load and keeps pagination scoped`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        connectivity.isOnline.value = true
        val date = PaperEdition.OnDate(LocalDate.of(2026, 12, 7))
        val latest = DiscoverFeed.PAPERS
        val previousResponse = CompletableDeferred<DiscoverPage>()
        val trending = paper.copy(id = "2601.00002")
        coEvery { repository.cached(latest) } returns null
        coEvery { repository.fetch(latest, 0) } returns DiscoverPage(listOf(paper))
        coEvery { repository.cachedPapers(any()) } returns null
        coEvery { repository.fetchPapers(date, 0) } coAnswers { previousResponse.await() }
        coEvery { repository.fetchPapers(PaperEdition.Trending, 0) } returns DiscoverPage(listOf(trending), 1)
        coEvery { repository.fetchPapers(PaperEdition.Trending, 1) } returns DiscoverPage(listOf(paper))
        val saved = SavedStateHandle()
        val vm = DiscoverViewModel(repository, connectivity, saved)
        try {
            runCurrent()
            vm.selectEdition(date)
            runCurrent()
            assertTrue(vm.ui.value.feeds.getValue(latest).loading)
            vm.selectEdition(PaperEdition.Trending)
            runCurrent()
            previousResponse.complete(DiscoverPage(emptyList()))
            runCurrent()
            assertEquals("trending", saved.get<String>("paperEdition"))
            assertEquals(listOf(trending), vm.ui.value.feeds.getValue(latest).page?.entries)
            vm.more(latest)
            runCurrent()
            assertEquals(listOf(trending, paper), vm.ui.value.feeds.getValue(latest).page?.entries)
            coVerify(exactly = 0) { repository.savePapers(date, any()) }
        } finally { stop(vm) }
    }

    @Test
    fun `models can fail while a sparse paper detail is still loading`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        connectivity.isOnline.value = true
        val response = CompletableDeferred<PaperResources?>()
        coEvery { repository.find(DiscoverFeed.PAPERS, paper.id) } returns paper
        coEvery { repository.paper(paper.id, "", true) } coAnswers { response.await() }
        coEvery { repository.relatedModels(paper.id, true) } throws IOException("Models failed")
        val vm = DiscoverDetailViewModel(SavedStateHandle(mapOf("feed" to "PAPERS", "id" to paper.id)), repository, connectivity)
        try {
            runCurrent()
            assertTrue(vm.state.value.modelsFailed)
            assertTrue(vm.state.value.loading)
            response.complete(PaperResources(paper.copy(takeaway = "", upvotes = 8), emptyList(), listOf("org/dataset"), emptyList()))
            runCurrent()
            assertEquals("A takeaway", vm.state.value.entry?.takeaway)
            assertEquals(listOf("org/dataset"), vm.state.value.datasets)
            assertTrue(vm.state.value.modelsFailed)
            assertFalse(vm.state.value.failed)
        } finally { stop(vm) }
    }

    @Test
    fun `both timestamp formats preserve midnight UTC and localize the display`() {
        assertEquals("Dec 7, 2026", publicationDate("2026-12-07T00:00:00Z", Locale.US))
        assertEquals("7 Dec 2026", publicationDate("2026-12-07T00:00:00.000Z", Locale.UK))
        assertNull(publicationDate("malformed", Locale.US))
    }

    private fun stop(vm: ViewModel) {
        vm.viewModelScope.cancel()
        Dispatchers.resetMain()
    }
}
