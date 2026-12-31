package com.ai.tinymodels.feature.discover

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.ai.tinymodels.data.discover.ArticleBlock
import com.ai.tinymodels.data.discover.DiscoverEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderRulesTest {
    private fun text(count: Int) = List(count) { ArticleBlock.Paragraph("words $it") }
    private fun heading(text: String, level: Int = 2) = ArticleBlock.Heading(level, text)

    @Test fun `each way of holding a phone or tablet has its layout`() {
        assertEquals(ReaderPanes.PHONE, readerPanes(360f, 760f))
        assertEquals(ReaderPanes.TWO, readerPanes(760f, 340f))
        assertEquals(ReaderPanes.TABLET, readerPanes(800f, 1240f))
        assertEquals(ReaderPanes.THREE, readerPanes(1240f, 760f))
        assertEquals("a small tablet on its side", ReaderPanes.TWO, readerPanes(900f, 560f))
        assertEquals("a small split window", ReaderPanes.PHONE, readerPanes(420f, 300f))
    }

    @Test fun `the contents are the article's larger headings with their places`() {
        val blocks = listOf(heading("Title", 1)) + text(2) + heading("Why") + text(1) + heading("Detail", 4) + heading("How", 3)
        assertEquals(listOf(ArticlePart("Why", 3), ArticlePart("How", 6)), articleParts(blocks, title = "Title"))
        assertEquals("one heading is not a list", emptyList<ArticlePart>(), articleParts(text(3) + heading("Only"), "x"))
    }

    @Test fun `the part being read is the last one that began`() {
        val parts = listOf(ArticlePart("Why", 3), ArticlePart("How", 9))
        assertNull(currentPart(parts, 0))
        assertEquals(0, currentPart(parts, 3))
        assertEquals(0, currentPart(parts, 8))
        assertEquals(1, currentPart(parts, 20))
    }

    @Test fun `an advert stands before a heading in the middle and never in a short post`() {
        assertNull(articleAdBlock(text(6) + heading("Late")))
        assertNull("no natural break", articleAdBlock(text(30)))
        val blocks = listOf(heading("Early")) + text(10) + heading("Middle") + text(10) + heading("End")
        assertEquals(11, articleAdBlock(blocks))
    }

    @Test fun `more to read leaves out this one and starts with shared subjects`() {
        val all = listOf(DiscoverEntry("a", "A", ""), DiscoverEntry("b", "B", ""), DiscoverEntry("c", "C", "", tags = listOf("vision")), DiscoverEntry("d", "D", ""))
        assertEquals(listOf("c", "a", "d"), moreToRead(all, DiscoverEntry("b", "B", "", tags = listOf("vision")), 3).map { it.id })
        assertEquals(emptyList<DiscoverEntry>(), moreToRead(listOf(all[0]), all[0], 3))
    }

    @Test fun `people are shown by their initials`() {
        assertEquals("MO", initials("Mina Okafor"))
        assertEquals("AL", initials("  Ada  King  Lovelace "))
        assertEquals("X", initials("xAI".take(1)))
        assertEquals("", initials(" "))
    }

    @Test fun `an abstract flows over the width of the screen and keeps its paragraphs`() {
        assertEquals("complex recurrent or convolutional networks.\n\nWe propose", unwrapped("complex recurrent or\n convolutional networks.\n\nWe\npropose"))
    }

    @Test fun `every page colour can be read in light and dark themes`() {
        fun contrast(a: Color, b: Color): Float {
            val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
            return (hi + .05f) / (lo + .05f)
        }
        for (base in listOf(lightColorScheme(), darkColorScheme())) {
            assertEquals(base, readerColors(base, ReaderPage.APP))
            for (page in listOf(ReaderPage.PAPER, ReaderPage.NIGHT)) {
                val colors = readerColors(base, page)
                assertTrue("$page text", contrast(colors.onSurface, colors.surface) >= 7f)
                assertTrue("$page quiet text", contrast(colors.onSurfaceVariant, colors.surface) >= 4.5f)
                assertTrue("$page accent", contrast(colors.primary, colors.surface) >= 4.5f)
                assertTrue("$page code", contrast(colors.onSurface, colors.surfaceContainerHighest) >= 4.5f)
            }
        }
        assertTrue(readerColors(lightColorScheme(), ReaderPage.NIGHT).surface.luminance() < .02f)
    }

    @Test fun `settings of the reader are not counted as articles`() {
        assertTrue(isArticleKey("huggingface/post"))
        for (key in listOf("#text_scale", "#page", "huggingface/post#progress")) assertEquals(key, false, isArticleKey(key))
    }

    @Test fun `what the page shows itself is not repeated in the text`() {
        val text = listOf(heading("A post", 1), ArticleBlock.Bullet("+62", null), ArticleBlock.Image("https://x/y.png", ""), heading("Why"), ArticleBlock.Bullet("+5% faster", null))
        assertEquals(text.drop(2), articleText(text, "A Post"))
        assertEquals("a counter later on is part of the text", 3, articleText(text(2) + ArticleBlock.Bullet("+62", null), "A post").size)
        assertEquals(text(3), articleText(text(3), "A post"))
        assertEquals("never empty", listOf(heading("A post", 1)), articleText(listOf(heading("A post", 1)), "A post"))
    }
}
