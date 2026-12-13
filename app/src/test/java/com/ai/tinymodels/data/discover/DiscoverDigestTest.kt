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
    fun `default digest selects three top papers in edition order`() {
        val papers = (1..4).map { item("2612.0000$it") }
        val posts = listOf(item("new-release"))
        val digest = selectDiscoverDigest(papers, posts, DiscoverFollows(), emptySet(), today)
        assertEquals(listOf("2612.00001", "2612.00002", "2612.00003"), digest.map { it.entry.id })
    }

    @Test
    fun `seen papers in an unchanged edition do not spill into the next digest`() {
        val papers = (1..4).map { item("2612.0000$it") }
        val digest = selectDiscoverDigest(
            papers, emptyList(), DiscoverFollows(),
            setOf("PAPERS:2612.00001", "PAPERS:2612.00002"), today
        )
        assertEquals(listOf("2612.00003"), digest.map { it.entry.id })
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
