package com.ai.tinymodels.data.discover

import com.ai.tinymodels.domain.model.DiscoverFollows
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.CancellationException

private const val DIGEST_SIZE = 3
private const val RECENT_POST_DAYS = 7L
private const val PAPER_DAYS = 7L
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
    val key: String get() = key(feed, entry.id)

    companion object {
        fun key(feed: DiscoverFeed, id: String) = "${feed.name}:$id"
    }
}

internal suspend fun loadDiscoverDigest(
    follows: DiscoverFollows,
    seen: Set<String>,
    today: LocalDate,
    fetchPapers: suspend () -> List<DiscoverEntry>,
    fetchPosts: suspend () -> List<DiscoverEntry>
): List<DiscoverDigestItem> {
    val papers = loadDigestFeed(fetchPapers)
    val posts = loadDigestFeed(fetchPosts)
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

/**
 * Papers from today back through the last week, stopping once there are enough new ones. Weekends
 * and holidays have no edition, and an edition that was already sent should not mean silence.
 */
internal suspend fun gatherDigestPapers(
    today: LocalDate,
    seen: Set<String>,
    fetch: suspend (LocalDate) -> List<DiscoverEntry>
): List<DiscoverEntry> {
    val found = LinkedHashMap<String, DiscoverEntry>()
    for (daysBack in 0L until PAPER_DAYS) {
        val edition = try {
            fetch(today.minusDays(daysBack))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (found.isEmpty()) throw failure
            break
        }
        edition.forEach { found.putIfAbsent(it.id, it) }
        if (found.keys.count { DiscoverDigestItem.key(DiscoverFeed.PAPERS, it) !in seen } >= DIGEST_SIZE) break
    }
    return found.values.toList()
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
    val recentPosts = posts.asSequence()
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
        .filterNot { it.key in seen }
    if (follows.isEmpty) {
        val post = recentPosts.firstOrNull()
        val unseen = paperItems.filterNot { it.key in seen }
        return unseen.take(if (post == null) DIGEST_SIZE else DIGEST_SIZE - 1) + listOfNotNull(post)
    }
    return (recentPosts + paperItems.asSequence())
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
