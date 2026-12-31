package com.ai.tinymodels.data.discover

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedPapersTest {
    @get:Rule val folder = TemporaryFolder()
    private val paper = DiscoverEntry(
        "2601.00001", "A paper", "2026-12-28", "Summary", "Mina Okafor, Layla Haddad", takeaway = "Short", takeawayModel = "m", upvotes = 12,
        githubRepo = "https://github.com/a/b", tags = listOf("edge"), organization = "Lab", githubStars = 5
    )

    @Test fun `saved papers survive a restart, the newest first`() {
        val file = File(folder.root, "saved/papers.json")
        SavedPapers(file).apply { set(paper, true); set(paper.copy(id = "2601.00002"), true) }
        val again = SavedPapers(file)
        assertEquals(listOf("2601.00002", "2601.00001"), again.all().map { it.id })
        assertEquals("nothing is lost for reading offline", paper, again.all().last())
    }

    @Test fun `saving twice keeps one and removing takes it out`() {
        val store = SavedPapers(File(folder.root, "p.json"))
        store.set(paper, true)
        store.set(paper.copy(upvotes = 90), true)
        assertEquals(listOf(90), store.all().map { it.upvotes })
        store.set(paper, false)
        assertEquals(emptyList<DiscoverEntry>(), store.all())
    }

    @Test fun `a damaged file starts empty and can be used again`() {
        val file = File(folder.root, "p.json").apply { writeText("{oops") }
        val store = SavedPapers(file)
        assertEquals(emptyList<DiscoverEntry>(), store.all())
        store.set(paper, true)
        assertEquals(1, SavedPapers(file).all().size)
    }
}
