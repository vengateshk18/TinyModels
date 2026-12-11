package com.ai.tinymodels.data.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleBlocksTest {
    private fun page(body: String) =
        """<html><head><meta property="og:title" content="T"></head><body><nav>Menu</nav>""" +
            """<div class="blog-content hf-sanitized"><div>$body</div></div><footer>Footer text</footer></body></html>"""

    @Test
    fun `article body keeps headings paragraphs lists code and quotes in order`() {
        val blocks = ArticleBlocks.parse(page(
            """<h1>Title</h1><p>Small models run <b>locally</b> &amp; privately.</p>""" +
                """<h2 id="why">Why it matters</h2><ul><li>Fast</li><li><p>Private</p></li></ul>""" +
                """<ol><li>First</li><li>Second</li></ol>""" +
                """<pre><code class="language-py">print(1)
    x = 2</code></pre><blockquote><p>Quoted words</p></blockquote>"""
        ))
        assertEquals(
            listOf(
                ArticleBlock.Heading(1, "Title"),
                ArticleBlock.Paragraph("Small models run locally & privately."),
                ArticleBlock.Heading(2, "Why it matters"),
                ArticleBlock.Bullet("Fast", null),
                ArticleBlock.Bullet("Private", null),
                ArticleBlock.Bullet("First", 1),
                ArticleBlock.Bullet("Second", 2),
                ArticleBlock.Code("print(1)\n    x = 2"),
                ArticleBlock.Quote("Quoted words")
            ),
            blocks
        )
    }

    @Test
    fun `only images from trusted blog hosts are kept`() {
        val blocks = ArticleBlocks.parse(page(
            """<p><img src="/blog/assets/post/chart.png" alt="A chart"></p>""" +
                """<img src="https://evil.example/x.png" alt="bad"><p>Done here.</p>"""
        ))
        assertEquals(
            listOf(
                ArticleBlock.Image("https://huggingface.co/blog/assets/post/chart.png", "A chart"),
                ArticleBlock.Paragraph("Done here.")
            ),
            blocks
        )
    }

    @Test
    fun `scripts styles and empty blocks are dropped`() {
        val blocks = ArticleBlocks.parse(page("""<script>alert(1)</script><style>p{}</style><p> </p><p>Kept</p>"""))
        assertEquals(listOf(ArticleBlock.Paragraph("Kept")), blocks)
    }

    @Test
    fun `blocks round trip through the offline cache format`() {
        val blocks = listOf(
            ArticleBlock.Heading(3, "H"), ArticleBlock.Paragraph("P \"quoted\""), ArticleBlock.Bullet("B", 4),
            ArticleBlock.Bullet("U", null), ArticleBlock.Code("a\n b"), ArticleBlock.Quote("Q"),
            ArticleBlock.Image("https://huggingface.co/blog/assets/a.png", "")
        )
        assertEquals(blocks, ArticleBlocks.decode(ArticleBlocks.encode(blocks)))
    }

    @Test
    fun `the current blog-content layout is read as the article body`() {
        val html = """<nav><p>Menu</p></nav><div class="blog-content copiable-code-container prose mx-auto">""" +
            """<h1>Phonon</h1><p>Speaks fifteen languages.</p></div><footer><p>Footer text</p></footer>"""
        assertEquals(
            listOf(ArticleBlock.Heading(1, "Phonon"), ArticleBlock.Paragraph("Speaks fifteen languages.")),
            ArticleBlocks.parse(html)
        )
    }

    @Test
    fun `class names containing angle brackets and the side navigation are ignored`() {
        val html = """<div class="blog-content prose [&amp;>:last-child]:mb-0">""" +
            """<h1 class="[&>a]:hidden flex">Phonon</h1>""" +
            """<div class="relative"><div class="SVELTE_HYDRATER contents" data-target="SideNavigation" """ +
            """data-props="{&quot;titleTree&quot;:[]}"><ul><li><a href="#a">Jump to a section</a></li></ul></div></div>""" +
            """<p class="[&>span]:italic">Speaks fifteen languages.</p></div>"""
        assertEquals(
            listOf(ArticleBlock.Heading(1, "Phonon"), ArticleBlock.Paragraph("Speaks fifteen languages.")),
            ArticleBlocks.parse(html)
        )
        val preview = DiscoverBlog.preview(html.replace("Speaks", "This post explains how the model speaks"))
        assertTrue("hidden" !in preview && "Jump to a section" !in preview)
    }

    @Test
    fun `a page without an article body has no blocks`() {
        assertTrue(ArticleBlocks.parse("<html><body><p>Not an article</p></body></html>").isEmpty())
    }

    @Test
    fun `reading time left counts words from the current block`() {
        val blocks = listOf(
            ArticleBlock.Paragraph(List(440) { "word" }.joinToString(" ")),
            ArticleBlock.Paragraph(List(220) { "word" }.joinToString(" "))
        )
        assertEquals(3, ArticleBlocks.minutesLeft(blocks, from = 0))
        assertEquals(1, ArticleBlocks.minutesLeft(blocks, from = 1))
        assertEquals(0, ArticleBlocks.minutesLeft(blocks, from = 2))
    }
}
