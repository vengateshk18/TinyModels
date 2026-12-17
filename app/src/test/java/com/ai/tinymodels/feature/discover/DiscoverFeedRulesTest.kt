package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.PaperEdition
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoverFeedRulesTest {
    private fun ui(feed: DiscoverFeed) = DiscoverUiState(feed, online = true, feeds = emptyMap())

    @Test fun `two columns start at 600dp`() {
        assertEquals(1, discoverColumns(360f))
        assertEquals(1, discoverColumns(599.9f))
        assertEquals(2, discoverColumns(600f))
        assertEquals(2, discoverColumns(1280f))
    }

    @Test fun `phone cards leave the blurb to the detail page and tablets show two lines`() {
        assertEquals(0, cardBlurbLines(smallestWidthDp = 360))
        assertEquals(0, cardBlurbLines(smallestWidthDp = 599))
        assertEquals(2, cardBlurbLines(smallestWidthDp = 600))
        assertEquals(2, cardBlurbLines(smallestWidthDp = 840))
    }

    @Test fun `the default paper order is named for what the list shows`() {
        assertEquals(R.string.discover_featured, paperSortLabel(PaperSort.DEFAULT, query = "", sourceOrder = false))
        assertEquals(R.string.discover_source_order, paperSortLabel(PaperSort.DEFAULT, query = " ", sourceOrder = true))
        assertEquals(R.string.discover_relevance, paperSortLabel(PaperSort.DEFAULT, query = " llm ", sourceOrder = true))
        assertEquals(R.string.discover_newest, paperSortLabel(PaperSort.NEWEST, query = "", sourceOrder = false))
        assertEquals(R.string.discover_most_upvoted, paperSortLabel(PaperSort.UPVOTES, query = "llm", sourceOrder = false))
    }

    @Test fun `edition choice marks today, yesterday and picked dates`() {
        val today = LocalDate.of(2026, 12, 17)
        assertEquals(EditionChoice.LATEST, editionChoice(PaperEdition.Latest, today))
        assertEquals(EditionChoice.TRENDING, editionChoice(PaperEdition.Trending, today))
        assertEquals(EditionChoice.TODAY, editionChoice(PaperEdition.OnDate(today), today))
        assertEquals(EditionChoice.YESTERDAY, editionChoice(PaperEdition.OnDate(today.minusDays(1)), today))
        assertEquals(EditionChoice.PICKED, editionChoice(PaperEdition.OnDate(today.minusDays(5)), today))
    }

    @Test fun `default feeds show no active filter chips`() {
        assertEquals(emptyList<DiscoverChip>(), activeFilterChips(ui(DiscoverFeed.PAPERS)))
        assertEquals(emptyList<DiscoverChip>(), activeFilterChips(ui(DiscoverFeed.BLOG)))
    }

    @Test fun `paper chips list the edition, shown papers and order only when changed`() {
        val state = ui(DiscoverFeed.PAPERS).copy(edition = PaperEdition.Trending, filter = PaperFilter.WITH_CODE,
            sort = PaperSort.UPVOTES, blogTag = "llm", oldestBlogFirst = true)
        assertEquals(listOf(DiscoverChip.Edition(PaperEdition.Trending), DiscoverChip.Show(PaperFilter.WITH_CODE),
            DiscoverChip.PaperOrder(PaperSort.UPVOTES)), activeFilterChips(state))
        assertEquals(listOf(DiscoverChip.Show(PaperFilter.ON_DEVICE)),
            activeFilterChips(ui(DiscoverFeed.PAPERS).copy(filter = PaperFilter.ON_DEVICE)))
    }

    @Test fun `blog chips list the category, tag and oldest first, ignoring paper options`() {
        val state = ui(DiscoverFeed.BLOG).copy(blogCategory = BlogCategory.CHANGELOG, blogTag = "llm",
            oldestBlogFirst = true, filter = PaperFilter.ON_DEVICE, edition = PaperEdition.Trending)
        assertEquals(listOf(DiscoverChip.Category(BlogCategory.CHANGELOG), DiscoverChip.Tag("llm"), DiscoverChip.Oldest),
            activeFilterChips(state))
    }

    @Test fun `blog tag options are the loaded tags plus the selected one, sorted once`() {
        val entries = listOf(
            DiscoverEntry("a", "A", "", tags = listOf("nlp", "llm")),
            DiscoverEntry("b", "B", "", tags = listOf("llm", " "))
        )
        assertEquals(listOf("audio", "llm", "nlp"), blogTagOptions(entries, selected = "audio"))
        assertEquals(listOf("llm", "nlp"), blogTagOptions(entries, selected = ""))
    }

    @Test fun `the byline joins the first author and a different organisation`() {
        assertEquals("Ada · Hugging Face",
            entryByline(DiscoverEntry("1", "T", "", authors = "Ada, Bo", organization = "Hugging Face")))
        assertEquals("Ada", entryByline(DiscoverEntry("1", "T", "", authors = "Ada", organization = "Ada")))
        assertEquals("Org", entryByline(DiscoverEntry("1", "T", "", organization = "Org")))
        assertEquals("", entryByline(DiscoverEntry("1", "T", "")))
    }

    @Test fun `paper cards keep at most two tags, code first`() {
        val paper = DiscoverEntry("1", "T", "", githubRepo = "https://github.com/a/b", githubStars = 40,
            hasMedia = true, comments = 3, tags = listOf("llm"))
        assertEquals(listOf(CardTag.Code(40), CardTag.Media), cardTags(paper, DiscoverFeed.PAPERS))
        val discussed = DiscoverEntry("2", "T", "", comments = 2, tags = listOf("llm", "nlp"))
        assertEquals(listOf(CardTag.Comments(2), CardTag.Topic("llm")), cardTags(discussed, DiscoverFeed.PAPERS))
        val quiet = DiscoverEntry("3", "T", "", comments = 0, githubRepo = "https://github.com/a/b")
        assertEquals(listOf(CardTag.Code(null)), cardTags(quiet, DiscoverFeed.PAPERS))
    }

    @Test fun `blog cards lead with the kind of post and the reading time`() {
        val post = DiscoverEntry("p", "T", "", changelog = true, community = true, readingMinutes = 6, tags = listOf("llm"))
        assertEquals(listOf(CardTag.Changelog, CardTag.ReadMinutes(6)), cardTags(post, DiscoverFeed.BLOG))
        val community = DiscoverEntry("q", "T", "", community = true, tags = listOf("llm"))
        assertEquals(listOf(CardTag.Community, CardTag.Topic("llm")), cardTags(community, DiscoverFeed.BLOG))
        assertEquals(emptyList<CardTag>(), cardTags(DiscoverEntry("r", "T", "", hasMedia = true), DiscoverFeed.BLOG))
    }

    private fun message(
        feed: DiscoverFeed = DiscoverFeed.PAPERS,
        online: Boolean = true,
        loaded: Boolean = true,
        loading: Boolean = false,
        failed: Boolean = false,
        entriesEmpty: Boolean,
        shownEmpty: Boolean,
        datedEdition: Boolean = false,
        queryBlank: Boolean = true,
        searching: Boolean = false
    ) = discoverFeedMessage(feed, online, loaded, loading, failed, entriesEmpty, shownEmpty, datedEdition, queryBlank, searching)

    @Test fun `offline with nothing saved asks to connect`() {
        assertEquals(DiscoverFeedMessage.OFFLINE_EMPTY, message(online = false, entriesEmpty = true, shownEmpty = true))
        assertEquals(DiscoverFeedMessage.OFFLINE_EMPTY,
            message(feed = DiscoverFeed.BLOG, online = false, loaded = false, entriesEmpty = true, shownEmpty = true))
        assertNull(message(online = false, entriesEmpty = false, shownEmpty = false))
    }

    @Test fun `an empty dated edition offers Latest and other empty feeds say so`() {
        assertEquals(DiscoverFeedMessage.EDITION_EMPTY, message(datedEdition = true, entriesEmpty = true, shownEmpty = true))
        assertEquals(DiscoverFeedMessage.EMPTY,
            message(datedEdition = true, queryBlank = false, entriesEmpty = true, shownEmpty = true))
        assertEquals(DiscoverFeedMessage.EMPTY,
            message(feed = DiscoverFeed.BLOG, datedEdition = true, entriesEmpty = true, shownEmpty = true))
        assertNull(message(datedEdition = true, queryBlank = false, entriesEmpty = true, shownEmpty = false))
        assertNull(message(loading = true, entriesEmpty = true, shownEmpty = true))
        assertNull(message(loaded = false, entriesEmpty = true, shownEmpty = true))
        assertNull(message(failed = true, entriesEmpty = true, shownEmpty = true))
    }

    @Test fun `no matches waits for loads and searches to finish`() {
        assertEquals(DiscoverFeedMessage.NO_PAPER_MATCHES, message(entriesEmpty = false, shownEmpty = true))
        assertEquals(DiscoverFeedMessage.NO_PAPER_MATCHES, message(online = false, entriesEmpty = false, shownEmpty = true))
        assertNull(message(entriesEmpty = false, shownEmpty = true, searching = true))
        assertNull(message(entriesEmpty = false, shownEmpty = true, loading = true))
        assertNull(message(entriesEmpty = false, shownEmpty = false))
        assertEquals(DiscoverFeedMessage.NO_BLOG_MATCHES,
            message(feed = DiscoverFeed.BLOG, loading = true, entriesEmpty = false, shownEmpty = true))
        assertNull(message(feed = DiscoverFeed.BLOG, entriesEmpty = false, shownEmpty = true, searching = true))
    }
}
