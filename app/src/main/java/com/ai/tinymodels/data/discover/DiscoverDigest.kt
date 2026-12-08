package com.ai.tinymodels.data.discover

import com.ai.tinymodels.domain.model.DiscoverFollows
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.CancellationException

private const val DIGEST_SIZE = 3
private const val RECENT_POST_DAYS = 7L
private val topicSeparators = Regex("[^\\p{L}\\p{M}\\p{N}]+")

internal data class DiscoverDigestTarget(val feed: DiscoverFeed, val id: String) {
    companion object {
        fun restore(feed: String?, id: String?): DiscoverDigestTarget? {
            if (id == null) return null
            return when (feed) {
                DiscoverFeed.PAPERS.name -> DiscoverFeed.PAPERS.takeIf { DiscoverFeeds.isPaperId(id) }
                DiscoverFeed.BLOG.name -> DiscoverFeed.BLOG.takeIf { DiscoverFeeds.blogId("/blog/$id") == id }
                else -> null
            }?.let { DiscoverDigestTarget(it, id) }
        }
    }
}

internal data class DiscoverDigestItem(val feed: DiscoverFeed, val entry: DiscoverEntry) {
    val key: String get() = "${feed.name}:${entry.id}"
}

internal suspend fun loadDiscoverDigest(
    follows: DiscoverFollows,
    seen: Set<String>,
    today: LocalDate,
    fetchPapers: suspend () -> List<DiscoverEntry>,
    fetchPosts: suspend () -> List<DiscoverEntry>
): List<DiscoverDigestItem> {
    val papers = loadDigestFeed(fetchPapers)
    val posts = if (follows.isEmpty) Result.success(emptyList()) else loadDigestFeed(fetchPosts)
    val items = selectDiscoverDigest(
        papers.getOrDefault(emptyList()), posts.getOrDefault(emptyList()), follows, seen, today
    )
    if (items.isEmpty()) {
        // Retry an outage when the available feed could not supply an eligible digest.
        papers.getOrThrow()
        posts.getOrThrow()
    }
    return items
}

private suspend fun loadDigestFeed(fetch: suspend () -> List<DiscoverEntry>): Result<List<DiscoverEntry>> =
    try {
        Result.success(fetch())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

internal fun selectDiscoverDigest(
    papers: List<DiscoverEntry>,
    posts: List<DiscoverEntry>,
    follows: DiscoverFollows,
    seen: Set<String>,
    today: LocalDate
): List<DiscoverDigestItem> {
    val paperItems = papers.distinctBy(DiscoverEntry::id).map { DiscoverDigestItem(DiscoverFeed.PAPERS, it) }
    if (follows.isEmpty) return paperItems.take(DIGEST_SIZE).filterNot { it.key in seen }

    val matchingPosts = posts.asSequence()
        .distinctBy(DiscoverEntry::id)
        .filter { entry ->
            val date = try {
                LocalDate.parse(entry.date.take(10))
            } catch (_: DateTimeParseException) {
                return@filter false
            }
            date in today.minusDays(RECENT_POST_DAYS)..today
        }
        .map { DiscoverDigestItem(DiscoverFeed.BLOG, it) }
    return (matchingPosts + paperItems.asSequence())
        .filter { it.key !in seen && it.entry.matches(follows) }
        .take(DIGEST_SIZE)
        .toList()
}

private fun DiscoverEntry.matches(follows: DiscoverFollows): Boolean {
    if (authors.split(',').any { author -> follows.authors.any { it.equals(author.trim(), ignoreCase = true) } }) {
        return true
    }
    val tagTerms = tags.map(String::asTopic)
    val searchable = " ${"$title $summary".asTopic()} "
    return follows.tagsAndTopics.asSequence()
        .map(String::asTopic)
        .filter(String::isNotBlank)
        .any { topic -> topic in tagTerms || " $topic " in searchable }
}

private fun String.asTopic(): String = lowercase().replace(topicSeparators, " ").trim()
