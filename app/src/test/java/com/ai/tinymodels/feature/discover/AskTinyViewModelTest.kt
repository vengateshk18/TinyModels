package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.ArticleBlock
import com.ai.tinymodels.data.discover.ArticleBlocks
import com.ai.tinymodels.data.documents.DocumentLibrary
import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.UnreadableDocument
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AskTinyViewModelTest {
    private val library = mockk<DocumentLibrary>()
    private lateinit var ask: AskTinyViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        ask = AskTinyViewModel(library)
    }
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `a paper is downloaded once, read and then opened in a chat`() {
        val file = CompletableDeferred<File>()
        var asked = 0
        coEvery { library.add(any<File>(), any()) } returns "doc"
        repeat(2) { ask.aboutPaper("Small Models: Part 1/2") { progress -> asked++; progress(.4f); file.await() } }
        assertEquals("a second tap does nothing", 1, asked)
        assertEquals(.4f, ask.state.value.progress)
        file.complete(File("x.pdf"))
        assertEquals("doc", ask.state.value.document)
        coVerify { library.add(File("x.pdf"), "Small Models: Part 1-2.pdf") }
        ask.opened()
        assertEquals(AskState(), ask.state.value)
    }

    @Test fun `a post becomes a document of its text`() {
        coEvery { library.addText(any(), any()) } returns "post"
        ask.aboutPost("A post", listOf(ArticleBlock.Heading(2, "Why"), ArticleBlock.Paragraph("Because.")))
        assertEquals("post", ask.state.value.document)
        coVerify { library.addText("A post.md", "# A post\n\n## Why\n\nBecause.") }
    }

    @Test fun `what went wrong is said and it can be tried again`() {
        ask.aboutPaper("A") { throw IOException() }
        assertEquals(R.string.reader_ask_error, ask.state.value.error)
        coEvery { library.add(any<File>(), any()) } throws UnreadableDocument(DocumentProblem.NO_TEXT_LAYER)
        ask.aboutPaper("A") { File("x.pdf") }
        assertEquals(R.string.documents_error_scan, ask.state.value.error)
        assertNull(ask.state.value.document)
        assertTrue(!ask.state.value.working)
        assertNotNull(ask.state.value.error)
    }

    @Test fun `an article is written as text without its pictures`() {
        val text = ArticleBlocks.toText("Title", listOf(
            ArticleBlock.Heading(1, "Title"), ArticleBlock.Bullet("one", null), ArticleBlock.Bullet("two", 2), ArticleBlock.Code("a = 1"),
            ArticleBlock.Quote("said"), ArticleBlock.Image("https://x/y.png", ""), ArticleBlock.Image("https://x/z.png", "A chart")
        ))
        assertEquals("# Title\n\n- one\n\n2. two\n\n```\na = 1\n```\n\n> said\n\nA chart", text)
    }
}
