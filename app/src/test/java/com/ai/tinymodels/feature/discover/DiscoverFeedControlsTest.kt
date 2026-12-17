package com.ai.tinymodels.feature.discover

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.PaperEdition
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app bar search, Filter and Sort sheets and active-filter chips of the Discover feed. */
@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverFeedControlsTest {
    private val repository = mockk<DiscoverSource>(relaxed = true)
    private val connectivity = object : NetworkMonitor {
        override val isOnline = MutableStateFlow(false)
    }

    private fun TestScope.withViewModel(saved: SavedStateHandle = SavedStateHandle(), block: (DiscoverViewModel) -> Unit) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = DiscoverViewModel(repository, connectivity, saved)
        try {
            runCurrent()
            block(vm)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `each tab keeps its own search state across tab switches and a restored screen`() = runTest {
        val saved = SavedStateHandle()
        withViewModel(saved) { vm ->
            vm.openSearch(DiscoverFeed.PAPERS)
            vm.setQuery("edge")
            assertTrue(vm.ui.value.searchOpen(DiscoverFeed.PAPERS))
            assertFalse(vm.ui.value.searchOpen(DiscoverFeed.BLOG))
            vm.select(DiscoverFeed.BLOG)
            vm.select(DiscoverFeed.PAPERS)
            assertTrue(vm.ui.value.searchOpen(DiscoverFeed.PAPERS))
            assertEquals("edge", vm.ui.value.query)
        }
        withViewModel(saved) { restored ->
            assertTrue(restored.ui.value.searchOpen(DiscoverFeed.PAPERS))
            assertFalse(restored.ui.value.searchOpen(DiscoverFeed.BLOG))
            assertEquals("edge", restored.ui.value.query)
        }
    }

    @Test
    fun `closing a tab's search clears only that tab's query`() = runTest {
        withViewModel { vm ->
            vm.openSearch(DiscoverFeed.PAPERS)
            vm.setQuery("edge")
            vm.openSearch(DiscoverFeed.BLOG)
            vm.setBlogQuery("llm")
            vm.closeSearch(DiscoverFeed.BLOG)
            assertFalse(vm.ui.value.searchOpen(DiscoverFeed.BLOG))
            assertEquals("", vm.ui.value.blogQuery)
            assertTrue(vm.ui.value.searchOpen(DiscoverFeed.PAPERS))
            assertEquals("edge", vm.ui.value.query)
            vm.closeSearch(DiscoverFeed.PAPERS)
            assertFalse(vm.ui.value.searchOpen(DiscoverFeed.PAPERS))
            assertEquals("", vm.ui.value.query)
        }
    }

    @Test
    fun `a restored query reopens its search field`() = runTest {
        withViewModel(SavedStateHandle(mapOf("blogQuery" to "llm"))) { vm ->
            assertTrue(vm.ui.value.searchOpen(DiscoverFeed.BLOG))
            assertFalse(vm.ui.value.searchOpen(DiscoverFeed.PAPERS))
        }
    }

    @Test
    fun `applying the paper filter sheet sets the edition and shown papers together`() = runTest {
        withViewModel { vm ->
            vm.applyPaperFilter(PaperFilterDraft(PaperEdition.Trending, PaperFilter.WITH_CODE))
            assertEquals(PaperEdition.Trending, vm.ui.value.edition)
            assertEquals(PaperFilter.WITH_CODE, vm.ui.value.filter)
            vm.applyPaperFilter(PaperFilterDraft())
            assertEquals(PaperEdition.Latest, vm.ui.value.edition)
            assertEquals(PaperFilter.ALL, vm.ui.value.filter)
        }
    }

    @Test
    fun `applying the blog filter sheet sets the category and tag together`() = runTest {
        withViewModel { vm ->
            vm.applyBlogFilter(BlogFilterDraft(BlogCategory.COMMUNITY, "llm"))
            assertEquals(BlogCategory.COMMUNITY, vm.ui.value.blogCategory)
            assertEquals("llm", vm.ui.value.blogTag)
            vm.applyBlogFilter(BlogFilterDraft())
            assertEquals(BlogCategory.ALL, vm.ui.value.blogCategory)
            assertEquals("", vm.ui.value.blogTag)
        }
    }

    @Test
    fun `clearing a chip resets just that option`() = runTest {
        withViewModel { vm ->
            vm.setBlogCategory(BlogCategory.CHANGELOG)
            vm.setBlogTag("llm")
            vm.setOldestBlogFirst(true)
            vm.clear(DiscoverChip.Tag("llm"))
            assertEquals("", vm.ui.value.blogTag)
            assertEquals(BlogCategory.CHANGELOG, vm.ui.value.blogCategory)
            assertTrue(vm.ui.value.oldestBlogFirst)
            vm.clear(DiscoverChip.Category(BlogCategory.CHANGELOG))
            vm.clear(DiscoverChip.Oldest)
            assertEquals(BlogCategory.ALL, vm.ui.value.blogCategory)
            assertFalse(vm.ui.value.oldestBlogFirst)

            vm.applyPaperFilter(PaperFilterDraft(PaperEdition.Trending, PaperFilter.ON_DEVICE))
            vm.setSort(PaperSort.NEWEST)
            vm.clear(DiscoverChip.Show(PaperFilter.ON_DEVICE))
            assertEquals(PaperFilter.ALL, vm.ui.value.filter)
            assertEquals(PaperSort.NEWEST, vm.ui.value.sort)
            vm.clear(DiscoverChip.PaperOrder(PaperSort.NEWEST))
            assertEquals(PaperSort.DEFAULT, vm.ui.value.sort)
            vm.clear(DiscoverChip.Edition(PaperEdition.Trending))
            assertEquals(PaperEdition.Latest, vm.ui.value.edition)
        }
    }

    @Test
    fun `filter sheet drafts reset to the defaults`() {
        assertEquals(PaperFilterDraft(PaperEdition.Latest, PaperFilter.ALL), PaperFilterDraft())
        assertEquals(BlogFilterDraft(BlogCategory.ALL, ""), BlogFilterDraft())
    }
}
