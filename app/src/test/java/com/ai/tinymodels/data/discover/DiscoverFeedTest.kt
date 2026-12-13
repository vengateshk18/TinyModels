package com.ai.tinymodels.data.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverFeedTest {
    @Test
    fun `paper details preserve votes and publisher links`() {
        val entry = DiscoverFeeds.papers("""[{"paper":{"id":"2601.00001","title":"Mobile AI",
            "upvotes":16,"projectPage":"https://project.example/paper","githubRepo":"https://github.com/org/repo"}}]""",
            0, 20).entries.single()
        assertEquals(16, entry.upvotes)
        assertEquals("https://project.example/paper", entry.projectPage)
        assertEquals("https://github.com/org/repo", entry.githubRepo)
    }

    @Test
    fun `paper detail extracts linked Hub resources and rejects unsafe links`() {
        val paper = DiscoverFeeds.paperResources("""{
            "id":"2601.00001","title":"Mobile AI","projectPage":"file:///private/file",
            "githubRepo":"https://github.com.example.org/org/repo",
            "linkedModels":[{"id":"org/model"}],"linkedDatasets":[{"id":"org/data"}],
            "linkedSpaces":[{"id":"org/demo"},{"id":"org/.."}]
        }""", "")
        assertEquals(null, paper.entry.projectPage)
        assertEquals(null, paper.entry.githubRepo)
        assertEquals(listOf("org/model"), paper.models)
        assertEquals(listOf("org/data"), paper.datasets)
        assertEquals(listOf("org/demo"), paper.spaces)
    }

    @Test
    fun `paper preview keeps source artwork and attributed summary`() {
        val response = """[
            {"thumbnail":"https://cdn-thumbnails.huggingface.co/social-thumbnails/papers/2601.00001.png",
             "paper":{"id":"2601.00001","title":"An edge model","summary":"Author abstract",
                      "ai_summary":"Short takeaway","ai_summary_model":"org/model"}}
        ]"""
        val entry = DiscoverFeeds.papers(response, 0, 20).entries.single()
        assertEquals("https://cdn-thumbnails.huggingface.co/social-thumbnails/papers/2601.00001.png", entry.thumbnail)
        assertEquals("Short takeaway", entry.takeaway)
        assertEquals("org/model", entry.takeawayModel)
        assertEquals("Author abstract", entry.summary)
        assertEquals("https://arxiv.org/abs/2601.00001", entry.arxivUrl)
        assertEquals("https://arxiv.org/pdf/2601.00001", entry.pdfUrl)
        assertTrue(!DiscoverFeeds.isPaperThumbnail("https://example.com/social-thumbnails/papers/2601.00001.png"))
    }

    @Test
    fun `papers are deduplicated without losing source paging and on-device research ranks first`() {
        val sample = """[
          {"paper":{"id":"2601.00001","title":"Ocean simulation","summary":"Abstract A"}},
          {"paper":{"id":"2601.00002","title":"Quantization for on-device AI","summary":"Abstract B"}},
          {"paper":{"id":"2601.00002","title":"Duplicate","summary":"Repeated"}}
        ]"""
        val page = DiscoverFeeds.papers(sample, page = 0, pageSize = 3)
        assertEquals(listOf("2601.00002", "2601.00001"), page.entries.map { it.id })
        assertEquals(1, page.next)
    }

    @Test
    fun `RSS preserves publisher order and ignores off-site links`() {
        val feed = DiscoverFeeds.blog("""<rss><channel>
            <item><title>New &amp; small</title><link>https://huggingface.co/blog/author/post</link></item>
            <item><title>Outside</title><link>https://example.com/blog/outside</link></item>
            </channel></rss>""")
        assertEquals(listOf("author/post"), feed.entries.map { it.id })
        assertEquals("New & small", feed.entries.single().title)
    }

    @Test
    fun `blog index enriches matching RSS entries with safe covers authors and upvotes`() {
        val entries = DiscoverPage(listOf(
            DiscoverEntry("author/post", "On-device news", "2026-12-07"),
            DiscoverEntry("archive", "Archive", "2026-11-01")
        ))
        val index = """<div data-target="Articles" data-props="{&quot;allBlogs&quot;:[
            {&quot;url&quot;:&quot;/blog/author/post&quot;,&quot;thumbnail&quot;:&quot;/blog/assets/post/cover.png&quot;,
            &quot;upvotes&quot;:12,&quot;authorsData&quot;:[{&quot;fullname&quot;:&quot;Ada Singh&quot;}]}]}"></div>"""
        val result = DiscoverBlog.withArtwork(entries, index).entries
        assertEquals("https://huggingface.co/blog/assets/post/cover.png", result.first().thumbnail)
        assertEquals("Ada Singh", result.first().authors)
        assertEquals(12, result.first().upvotes)
        assertEquals(entries.entries.last(), result.last())
        assertEquals(null, DiscoverBlog.imageUrl("https://example.com/blog/assets/post/cover.png"))
    }

    @Test
    fun `related models require a runnable file and blog previews exclude surrounding chrome`() {
        val models = DiscoverFeeds.compatibleModels("""[
            {"id":"org/weights","siblings":[{"rfilename":"weights.safetensors"}]},
            {"id":"org/projector","siblings":[{"rfilename":"mmproj-model.gguf"}]},
            {"id":"org/local","siblings":[{"rfilename":"model.gguf"}]}
        ]""")
        assertEquals(listOf("org/local"), models)
        val preview = DiscoverBlog.preview("""<main><p>Unrelated chrome should never appear in a preview.</p>
            <div class="prose hf-sanitized"><div><p>This is the text of a Hugging Face article about on-device models.</p></div></div>
            <p>Related site chrome after the article should never appear in a preview.</p></main>""")
        assertTrue("on-device models" in preview)
        assertTrue("Unrelated chrome" !in preview)
        assertTrue("Related site chrome" !in preview)
    }

    @Test
    fun `blog previews read the current blog-content layout`() {
        val preview = DiscoverBlog.preview("""<main><p>Unrelated chrome should never appear in a preview.</p>
            <div class="blog-content copiable-code-container prose mx-auto mb-8"><div>
            <p>This article explains how small speech models now support fifteen languages.</p></div></div>
            <p>Related site chrome after the article should never appear in a preview.</p></main>""")
        assertTrue("fifteen languages" in preview)
        assertTrue("Unrelated chrome" !in preview)
        assertTrue("Related site chrome" !in preview)
    }
}

class DiscoverReportRegressionTest {
    @org.junit.Test
    fun `compatible models drop invalid repository identifiers`() {
        val result = DiscoverFeeds.compatibleModels("""[
            {"id":"org/..","siblings":[{"rfilename":"file.gguf"}]},
            {"id":"org/model?query","siblings":[{"rfilename":"file.gguf"}]},
            {"id":"org/real","siblings":[{"rfilename":"file.gguf"}]}
        ]""")
        org.junit.Assert.assertEquals(listOf("org/real"), result)
    }

    @org.junit.Test
    fun `paper detail has an additive merge for sparse publisher fields`() {
        val base = DiscoverEntry("2601.00001", "Paper", "2026-01-01", takeaway = "Keep this", takeawayModel = "org/model")
        val detail = DiscoverFeeds.paperResources("""{"id":"2601.00001","title":"Paper","upvotes":8}""", "").entry
        val merged = base.mergeWith(detail)
        org.junit.Assert.assertEquals("Keep this", merged.takeaway)
        org.junit.Assert.assertEquals("org/model", merged.takeawayModel)
        org.junit.Assert.assertEquals(8, merged.upvotes)
    }

    @org.junit.Test
    fun `blog API page opens publisher art and retains a server cursor`() {
        val json = """{"pageIndex":0,"numItemsPerPage":1,"numTotalItems":2,"allBlogs":[
            {"url":"/blog/author/a","title":"An article","publishedAt":"2026-01-01T00:00:00Z","tags":["guide"],
            "thumbnail":"/blog/assets/a.png","canonical":false,"authorsData":[{"fullname":"Ada"}]}
        ]}"""
        val page = DiscoverBlog.page(json)
        org.junit.Assert.assertEquals(1, page.next)
        val entry = page.entries.single()
        org.junit.Assert.assertEquals("https://huggingface.co/blog/assets/a.png", entry.thumbnail)
        org.junit.Assert.assertEquals(listOf("guide"), entry.tags)
        org.junit.Assert.assertTrue(entry.community)
    }
}

class DiscoverEditionAndCardTest {
    @Test
    fun `daily feed exposes research topics and preserves them when detail is sparse`() {
        val daily = DiscoverFeeds.papers(
            """[{"organization":{"fullname":"Mobile AI Lab"},"numComments":3,"mediaUrls":["https://example.com/figure"],
                "paper":{"id":"2612.10531","title":"Small Language Models","ai_keywords":["quantization","inference"],
                "submittedOnDailyAt":"2026-12-08T00:00:00Z"}}]""",
            page = 0, pageSize = 20, prioritizeOnDevice = false
        ).entries.single()
        val resource = DiscoverFeeds.paperResources(
            """{"id":"2612.10531","title":"Small Language Models","githubStars":120,"numTotalDatasets":4}""", ""
        )

        val entry = daily.mergeWith(resource.entry)
        assertEquals(listOf("quantization", "inference"), entry.tags)
        assertEquals("Mobile AI Lab", entry.organization)
        assertEquals(3, entry.comments)
        assertEquals("2026-12-08T00:00:00Z", entry.submittedAt)
        assertEquals(120, entry.githubStars)
        assertTrue(entry.hasMedia)
        assertEquals(4, resource.totalDatasets)
        assertTrue(resource.datasets.isEmpty())
    }

    @Test
    fun `trending browse retains the publisher ranking even when a later paper runs on-device`() {
        val daily = DiscoverFeeds.papers(
            """[{"paper":{"id":"2612.10531","title":"First"}},{"paper":{"id":"2612.10532","title":"Mobile inference"}}]""",
            page = 0, pageSize = 2, prioritizeOnDevice = false
        )

        assertEquals(listOf("2612.10531", "2612.10532"), daily.entries.map { it.id })
        assertEquals(1, daily.next)
    }

    @Test
    fun `paper edition requests use distinct validated date and trending parameters`() {
        val date = PaperEdition.OnDate(java.time.LocalDate.of(2026, 12, 7))
        assertEquals("limit=20&p=2&date=2026-12-07", date.query(2, 20))
        assertEquals(date, PaperEdition.restore(date.key))
        assertEquals("limit=20&p=1&sort=trending", PaperEdition.Trending.query(1, 20))
        assertEquals(PaperEdition.Latest, PaperEdition.restore("2026-12-07&sort=random"))
    }
}
