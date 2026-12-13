package com.ai.tinymodels.data.discover

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayPaperTest {
    private val hour = 60 * 60 * 1000L
    private val quiet = DiscoverEntry("2601.00001", "Quiet", "2026-12-10", upvotes = 3)
    private val loud = DiscoverEntry("2601.00002", "Loud", "2026-12-10", upvotes = 40)
    private val tied = DiscoverEntry("2601.00003", "Tied", "2026-12-10", upvotes = 40)

    @Test
    fun `the most upvoted paper wins and ties keep feed order`() {
        assertEquals(loud, TodayPaper.pick(listOf(quiet, loud, tied)))
        assertEquals(quiet, TodayPaper.pick(listOf(quiet.copy(upvotes = null), quiet)))
        assertNull(TodayPaper.pick(emptyList()))
    }

    @Test
    fun `a feed older than six hours is stale`() {
        val now = 100 * hour
        assertFalse(TodayPaper.isStale(updatedAt = now - 5 * hour, now = now))
        assertTrue(TodayPaper.isStale(updatedAt = now - 7 * hour, now = now))
        assertTrue(TodayPaper.isStale(updatedAt = 0, now = now))
    }

    @Test
    fun `fresh cache is used without touching the network`() = runTest {
        val source = mockk<DiscoverSource>(relaxed = true)
        coEvery { source.cached(DiscoverFeed.PAPERS) } returns DiscoverPage(listOf(quiet, loud), updatedAt = 99 * hour)
        val paper = TodayPaper.load(source, online = true, now = 100 * hour)
        assertEquals(loud, paper)
        coVerify(exactly = 0) { source.fetch(any(), any()) }
    }

    @Test
    fun `stale cache refreshes online and saves the new edition`() = runTest {
        val source = mockk<DiscoverSource>(relaxed = true)
        coEvery { source.cached(DiscoverFeed.PAPERS) } returns DiscoverPage(listOf(quiet), updatedAt = 1)
        coEvery { source.fetch(DiscoverFeed.PAPERS, 0) } returns DiscoverPage(listOf(tied))
        assertEquals(tied, TodayPaper.load(source, online = true, now = 100 * hour))
        coVerify { source.save(DiscoverFeed.PAPERS, DiscoverPage(listOf(tied), updatedAt = 100 * hour)) }
    }

    @Test
    fun `a failed refresh or offline device falls back to the saved paper`() = runTest {
        val source = mockk<DiscoverSource>(relaxed = true)
        coEvery { source.cached(DiscoverFeed.PAPERS) } returns DiscoverPage(listOf(quiet), updatedAt = 1)
        coEvery { source.fetch(DiscoverFeed.PAPERS, 0) } throws IOException("offline")
        assertEquals(quiet, TodayPaper.load(source, online = true, now = 100 * hour))
        assertEquals(quiet, TodayPaper.load(source, online = false, now = 100 * hour))
        coVerify(exactly = 1) { source.fetch(any(), any()) }
    }
}
