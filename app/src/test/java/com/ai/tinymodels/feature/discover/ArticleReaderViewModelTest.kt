package com.ai.tinymodels.feature.discover

import androidx.lifecycle.SavedStateHandle
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.ArticleBlock
import com.ai.tinymodels.data.discover.DiscoverArticle
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverPage
import com.ai.tinymodels.data.discover.DiscoverSource
import io.mockk.coEvery
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A post opens straight into its text, so the reader itself finds out who wrote it and what it looks like. */
@OptIn(ExperimentalCoroutinesApi::class)
class ArticleReaderViewModelTest {
    private val listed = DiscoverEntry("lab/post", "Listed title", "2026-12-27")
    private val text = listOf(ArticleBlock.Heading(1, "Listed title"), ArticleBlock.Paragraph("Hello"))
    private val source = mockk<DiscoverSource>(relaxed = true) {
        coEvery { find(DiscoverFeed.BLOG, "lab/post") } returns listed
        coEvery { articleBlocks(any(), any()) } returns text
        coEvery { cached(DiscoverFeed.BLOG) } returns DiscoverPage(listOf(listed, listed.copy(id = "lab/other")))
        coEvery { article(any(), any()) } returns DiscoverArticle("Hello", "https://huggingface.co/a.png", "Elin Karlsson", 4, "Full title", 6)
    }
    private val positions = mockk<ArticleReadingPositions>(relaxed = true) { coEvery { page } returns ReaderPage.PAPER }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun open() = ArticleReaderViewModel(SavedStateHandle(mapOf("id" to "lab/post")), object : NetworkMonitor {
        override val isOnline = MutableStateFlow(true)
    }, source, positions).state.value

    @Test fun `an opened post shows its writer, picture and other posts`() {
        val state = open()
        assertEquals("Elin Karlsson", state.entry?.authors)
        assertEquals("https://huggingface.co/a.png", state.entry?.thumbnail)
        assertEquals("Full title", state.entry?.title)
        assertEquals(text, state.blocks)
        assertEquals(listOf("lab/other"), state.more.map { it.id })
        assertEquals(ReaderPage.PAPER, state.page)
    }

    @Test fun `the text is shown even when its details cannot be loaded`() {
        coEvery { source.article(any(), any()) } throws IOException()
        val state = open()
        assertEquals("its title stands in the header", text.drop(1), state.blocks)
        assertEquals("Listed title", state.entry?.title)
        assertFalse(state.failed)
    }

    @Test fun `a post without text says so and keeps its title`() {
        coEvery { source.articleBlocks(any(), any()) } returns emptyList()
        val state = open()
        assertTrue(state.failed)
        assertEquals("Full title", state.entry?.title)
    }
}
