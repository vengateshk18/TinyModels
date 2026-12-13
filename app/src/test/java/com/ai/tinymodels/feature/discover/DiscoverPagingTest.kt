package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoverPagingTest {
    @Test
    fun `paper filters use loaded matches and sort after merging remote results`() {
        val mobile = DiscoverEntry("2601.00001", "Quantized models", "2026-01-03",
            authors = "Ada Rivera", upvotes = 2, githubRepo = "https://github.com/org/model")
        val cloud = DiscoverEntry("2601.00002", "Cloud models", "2026-01-02", upvotes = 12)
        assertEquals(listOf(mobile), browsePapers(listOf(mobile, cloud), emptyList(), "quantized ada",
            PaperFilter.WITH_CODE, PaperSort.DEFAULT))
        assertEquals(listOf(cloud, mobile), browsePapers(listOf(mobile, cloud), listOf(cloud), "models",
            PaperFilter.ALL, PaperSort.UPVOTES))
    }

    @Test
    fun `page overlap retains ordering and only adds new entries`() {
        val first = DiscoverEntry("first", "First", "")
        val second = DiscoverEntry("second", "Second", "")
        val merged = appendPage(DiscoverPage(listOf(first), 1), DiscoverPage(listOf(first, second), 2))
        assertEquals(listOf(first, second), merged.entries)
        assertEquals(2, merged.next)
        assertEquals(3, appendPage(merged, DiscoverPage(listOf(second), 3)).next)
        assertNull(appendPage(merged, DiscoverPage(emptyList())).next)
    }
}

class DiscoverDatesRegressionTest {
    @org.junit.Test
    fun `newest sort is chronological for mixed precision publication dates`() {
        val older = DiscoverEntry("old", "Old", "2026-12-07T00:00:00Z")
        val newer = DiscoverEntry("new", "New", "2026-12-07T00:00:00.125Z")
        org.junit.Assert.assertEquals(listOf(newer, older), browseBlog(listOf(older, newer), "", false))
    }
}
