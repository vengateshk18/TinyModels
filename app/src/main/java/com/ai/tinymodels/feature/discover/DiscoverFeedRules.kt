package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.DiscoverEntry
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.PaperEdition
import java.time.LocalDate

/** Small, pure rules behind the Discover feed list, its app bar, sheets and cards. */

/** Two columns from 600dp, so landscape phones and tablets use their width; one column below. */
internal fun discoverColumns(widthDp: Float): Int = if (widthDp >= 600f) 2 else 1

/** Blurb lines on a feed card: none on phones (the detail page has it), two on tablets. */
internal fun cardBlurbLines(smallestWidthDp: Int): Int = if (smallestWidthDp >= 600) 2 else 0

/** The label of a paper order. The default reads as Featured, Source order (other editions) or Relevance (searching). */
internal fun paperSortLabel(sort: PaperSort, query: String, sourceOrder: Boolean): Int = when (sort) {
    PaperSort.DEFAULT -> when {
        query.isNotBlank() -> R.string.discover_relevance
        sourceOrder -> R.string.discover_source_order
        else -> R.string.discover_featured
    }
    PaperSort.NEWEST -> R.string.discover_newest
    PaperSort.UPVOTES -> R.string.discover_most_upvoted
}

/** The chips of the Edition group in the paper Filter sheet. */
internal enum class EditionChoice { LATEST, TRENDING, TODAY, YESTERDAY, PICKED }

internal fun editionChoice(edition: PaperEdition, today: LocalDate): EditionChoice = when (edition) {
    PaperEdition.Latest -> EditionChoice.LATEST
    PaperEdition.Trending -> EditionChoice.TRENDING
    is PaperEdition.OnDate -> when (edition.date) {
        today -> EditionChoice.TODAY
        today.minusDays(1) -> EditionChoice.YESTERDAY
        else -> EditionChoice.PICKED
    }
}

/** One filter or order that differs from the default, shown as a removable chip under the tabs. */
internal sealed interface DiscoverChip {
    data class Edition(val edition: PaperEdition) : DiscoverChip
    data class Show(val filter: PaperFilter) : DiscoverChip
    data class PaperOrder(val sort: PaperSort) : DiscoverChip
    data class Category(val category: BlogCategory) : DiscoverChip
    data class Tag(val tag: String) : DiscoverChip
    data object Oldest : DiscoverChip
}

/** The current tab's non-default options, in the order the sheets list them. */
internal fun activeFilterChips(ui: DiscoverUiState): List<DiscoverChip> = when (ui.feed) {
    DiscoverFeed.PAPERS -> listOfNotNull(
        DiscoverChip.Edition(ui.edition).takeIf { ui.edition != PaperEdition.Latest },
        DiscoverChip.Show(ui.filter).takeIf { ui.filter != PaperFilter.ALL },
        DiscoverChip.PaperOrder(ui.sort).takeIf { ui.sort != PaperSort.DEFAULT },
    )
    DiscoverFeed.BLOG -> listOfNotNull(
        DiscoverChip.Category(ui.blogCategory).takeIf { ui.blogCategory != BlogCategory.ALL },
        DiscoverChip.Tag(ui.blogTag).takeIf { ui.blogTag.isNotBlank() },
        DiscoverChip.Oldest.takeIf { ui.oldestBlogFirst },
    )
}

/** The paper Filter sheet's choices until Apply. The defaults are what Reset restores. */
internal data class PaperFilterDraft(val edition: PaperEdition = PaperEdition.Latest, val filter: PaperFilter = PaperFilter.ALL)

/** The blog Filter sheet's choices until Apply. The defaults are what Reset restores. */
internal data class BlogFilterDraft(val category: BlogCategory = BlogCategory.ALL, val tag: String = "")

/** Every tag of the loaded posts, plus the selected one so it can still be seen and cleared. */
internal fun blogTagOptions(entries: List<DiscoverEntry>, selected: String): List<String> =
    (entries.flatMap(DiscoverEntry::tags) + selected).filter(String::isNotBlank).distinct().sorted()

/** The first author, then the organisation when it differs. */
internal fun entryByline(entry: DiscoverEntry): String {
    val author = entry.authors.substringBefore(", ").takeIf(String::isNotBlank)
    return listOfNotNull(author, entry.organization.takeIf { it.isNotBlank() && it != author }).joinToString(" · ")
}

/** A small metadata tag on a feed card. */
internal sealed interface CardTag {
    data object Changelog : CardTag
    data object Community : CardTag
    data class ReadMinutes(val minutes: Int) : CardTag
    data class Code(val stars: Int?) : CardTag
    data object Media : CardTag
    data class Comments(val count: Int) : CardTag
    data class Topic(val label: String) : CardTag
}

/** The most telling metadata of an entry for a compact card, at most [limit] of them. */
internal fun cardTags(entry: DiscoverEntry, feed: DiscoverFeed, limit: Int = 2): List<CardTag> {
    val kind = when (feed) {
        DiscoverFeed.PAPERS -> listOfNotNull(
            entry.githubRepo?.let { CardTag.Code(entry.githubStars) },
            CardTag.Media.takeIf { entry.hasMedia },
        )
        DiscoverFeed.BLOG -> listOfNotNull(
            when {
                entry.changelog -> CardTag.Changelog
                entry.community -> CardTag.Community
                else -> null
            },
            entry.readingMinutes?.let(CardTag::ReadMinutes),
        )
    }
    val comments = entry.comments?.takeIf { it > 0 }?.let(CardTag::Comments)
    val topics = entry.tags.filter(String::isNotBlank).map(CardTag::Topic)
    return (kind + listOfNotNull(comments) + topics).take(limit)
}

/** The full-width message a feed shows instead of (or above) its cards. */
internal enum class DiscoverFeedMessage { OFFLINE_EMPTY, EDITION_EMPTY, EMPTY, NO_PAPER_MATCHES, NO_BLOG_MATCHES }

/**
 * Which message, if any, the feed shows. [entriesEmpty] is about the loaded page and [shownEmpty]
 * about the cards after search and filters; [searching] is a remote paper or blog archive search.
 */
internal fun discoverFeedMessage(
    feed: DiscoverFeed, online: Boolean, loaded: Boolean, loading: Boolean, failed: Boolean,
    entriesEmpty: Boolean, shownEmpty: Boolean, datedEdition: Boolean, queryBlank: Boolean, searching: Boolean
): DiscoverFeedMessage? = when {
    !online && entriesEmpty -> DiscoverFeedMessage.OFFLINE_EMPTY
    entriesEmpty -> when {
        !online || failed || loading || !loaded -> null
        feed == DiscoverFeed.PAPERS && datedEdition && queryBlank -> DiscoverFeedMessage.EDITION_EMPTY
        shownEmpty -> DiscoverFeedMessage.EMPTY
        else -> null
    }
    !shownEmpty || searching -> null
    feed == DiscoverFeed.PAPERS -> if (loading) null else DiscoverFeedMessage.NO_PAPER_MATCHES
    else -> DiscoverFeedMessage.NO_BLOG_MATCHES
}
