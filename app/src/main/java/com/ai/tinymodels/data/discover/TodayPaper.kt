package com.ai.tinymodels.data.discover

import kotlinx.coroutines.CancellationException

/** Picks the paper shown on Home and in the "Today's top paper" widget. */
internal object TodayPaper {
    private const val STALE_AFTER_MILLIS = 6 * 60 * 60 * 1000L

    /** The most upvoted paper; ties keep the feed's own order. */
    fun pick(entries: List<DiscoverEntry>): DiscoverEntry? =
        entries.withIndex().maxWithOrNull(compareBy<IndexedValue<DiscoverEntry>> { it.value.upvotes ?: -1 }
            .thenByDescending { it.index })?.value

    fun isStale(updatedAt: Long, now: Long): Boolean = now - updatedAt > STALE_AFTER_MILLIS

    /** Uses the saved Papers feed and refreshes it online once it is older than six hours. */
    suspend fun load(source: DiscoverSource, online: Boolean, now: Long): DiscoverEntry? {
        val cached = source.cached(DiscoverFeed.PAPERS)
        if (cached != null && !isStale(cached.updatedAt, now)) return pick(cached.entries)
        if (!online) return cached?.let { pick(it.entries) }
        return try {
            val fresh = source.fetch(DiscoverFeed.PAPERS, page = 0).copy(updatedAt = now)
            if (fresh.entries.isEmpty()) return cached?.let { pick(it.entries) }
            source.save(DiscoverFeed.PAPERS, fresh)
            pick(fresh.entries)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            cached?.let { pick(it.entries) }
        }
    }
}
