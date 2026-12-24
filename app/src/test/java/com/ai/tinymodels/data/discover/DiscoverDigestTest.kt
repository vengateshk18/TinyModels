package com.ai.tinymodels.data.discover

import com.ai.tinymodels.domain.model.DiscoverFollows
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoverDigestTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test
    fun `default digest is two top papers and one recent post`() {
        val papers = (1..4).map { item("2612.0000$it") }
        val posts = listOf(item("old").copy(date = "2026-11-01T07:00:00Z"), item("new-release"))
        val digest = selectDiscoverDigest(papers, posts, DiscoverFollows(), emptySet(), today)
        assertEquals(listOf("2612.00001", "2612.00002", "new-release"), digest.map { it.entry.id })
    }

    @Test
    fun `papers fill the digest when there is no new post`() {
        val papers = (1..4).map { item("2612.0000$it") }
        val digest = selectDiscoverDigest(papers, listOf(item("read")), DiscoverFollows(), setOf("BLOG:read"), today)
        assertEquals(listOf("2612.00001", "2612.00002", "2612.00003"), digest.map { it.entry.id })
    }

    @Test
    fun `papers already sent are skipped for the next best ones`() {
        val papers = (1..4).map { item("2612.0000$it") }
        val digest = selectDiscoverDigest(
            papers, emptyList(), DiscoverFollows(),
            setOf("PAPERS:2612.00001", "PAPERS:2612.00002"), today
        )
        assertEquals(listOf("2612.00003", "2612.00004"), digest.map { it.entry.id })
    }

    @Test
    fun `quiet days look further back until enough unseen papers are found`() = runBlocking {
        val asked = mutableListOf<LocalDate>()
        val found = gatherDigestPapers(today, seen = setOf("PAPERS:2612.00001")) { day ->
            asked += day
            when (day) {
                today -> emptyList()
                today.minusDays(1) -> listOf(item("2612.00001"), item("2612.00002"))
                today.minusDays(2) -> listOf(item("2612.00003"), item("2612.00004"))
                else -> error("looked too far")
            }
        }
        assertEquals(listOf("2612.00001", "2612.00002", "2612.00003", "2612.00004"), found.map { it.id })
        assertEquals(listOf(today, today.minusDays(1), today.minusDays(2)), asked)
    }

    @Test
    fun `an old edition that fails to load does not lose the papers already found`() = runBlocking {
        val found = gatherDigestPapers(today, emptySet()) { day ->
            if (day == today) listOf(item("2612.00001")) else throw IOException("offline")
        }
        assertEquals(listOf("2612.00001"), found.map { it.id })
    }

    @Test(expected = IOException::class)
    fun `an outage with nothing found is reported so the work can retry`() {
        runBlocking { gatherDigestPapers(today, emptySet()) { throw IOException("offline") } }
    }

    @Test
    fun `follows match whole authors and tags locally and skip old posts`() {
        val papers = listOf(
            item("2612.00001").copy(authors = "Anne Li, Rosa Flores"),
            item("2612.00002").copy(authors = "Jeanne Li"),
            item("2612.00003").copy(title = "On-device learning for phones")
        )
        val posts = listOf(
            item("recent").copy(tags = listOf("ON-device")),
            item("already-seen").copy(tags = listOf("on-device")),
            item("old").copy(tags = listOf("on-device"), date = "2026-11-01T07:00:00Z")
        )
        val digest = selectDiscoverDigest(
            papers, posts, DiscoverFollows(authors = setOf("anne li"), tagsAndTopics = setOf("on device")),
            setOf("BLOG:already-seen"), today
        )
        assertEquals(listOf("recent", "2612.00001", "2612.00003"), digest.map { it.entry.id })
    }

    @Test
    fun `follow editor discards blanks and case-insensitive duplicates`() {
        assertEquals(
            DiscoverFollows(tagsAndTopics = setOf("On-device", "Mobile"), authors = setOf("Anne Li")),
            DiscoverFollows.parse(" On-device, Mobile\n, ON-DEVICE ", "Anne Li\nanne li")
        )
    }

    @Test
    fun `blog outage still delivers matching papers`() = runBlocking {
        val digest = loadDiscoverDigest(
            DiscoverFollows(tagsAndTopics = setOf("mobile")), emptySet(), today,
            fetchPapers = { listOf(item("2612.00001").copy(tags = listOf("mobile"))) },
            fetchPosts = { throw IOException("Blog unavailable") }
        )
        assertEquals(listOf("2612.00001"), digest.map { it.entry.id })
    }

    @Test
    fun `paper outage still delivers matching posts`() = runBlocking {
        val digest = loadDiscoverDigest(
            DiscoverFollows(tagsAndTopics = setOf("mobile")), emptySet(), today,
            fetchPapers = { throw IOException("Papers unavailable") },
            fetchPosts = { listOf(item("mobile-release").copy(tags = listOf("mobile"))) }
        )
        assertEquals(listOf("mobile-release"), digest.map { it.entry.id })
    }

    @Test
    fun `digest target validates paper and nested blog IDs before navigation`() {
        assertEquals(
            DiscoverDigestTarget(DiscoverFeed.PAPERS, "2612.00001"),
            DiscoverDigestTarget.restore("PAPERS", "2612.00001")
        )
        assertEquals(
            DiscoverDigestTarget(DiscoverFeed.BLOG, "team/post"),
            DiscoverDigestTarget.restore("BLOG", "team/post")
        )
        assertNull(DiscoverDigestTarget.restore("PAPERS", "post"))
        assertNull(DiscoverDigestTarget.restore("BLOG", "../post"))
        assertNull(DiscoverDigestTarget.restore("OTHER", "2612.00001"))
    }

    private fun item(id: String) = DiscoverEntry(id, "Title $id", "2026-12-08T09:00:00Z")
}
