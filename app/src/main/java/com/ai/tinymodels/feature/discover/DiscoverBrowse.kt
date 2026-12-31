package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.data.discover.DiscoverEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal data class DiscoverSearch(
    val query: String = "",
    val entries: List<DiscoverEntry> = emptyList(),
    val loading: Boolean = false,
    val failure: DiscoverFailure? = null
)

internal enum class PaperFilter { ALL, ON_DEVICE, WITH_CODE, SAVED }
internal enum class PaperSort { DEFAULT, NEWEST, UPVOTES }

internal fun browsePapers(
    loaded: List<DiscoverEntry>, remote: List<DiscoverEntry>, query: String,
    filter: PaperFilter, sort: PaperSort
): List<DiscoverEntry> {
    val terms = query.trim().split(Regex("\\s+")).filter(String::isNotBlank)
    val local = if (terms.isEmpty()) loaded else loaded.filter { entry ->
        val text = "${entry.id} ${entry.title} ${entry.authors} ${entry.summary} ${entry.takeaway}"
        terms.all { text.contains(it, ignoreCase = true) }
    }
    val matches = (remote + local).distinctBy(DiscoverEntry::id).filter {
        when (filter) {
            PaperFilter.ALL -> true
            PaperFilter.ON_DEVICE -> it.onDevice
            PaperFilter.SAVED -> true
            PaperFilter.WITH_CODE -> it.githubRepo != null
        }
    }
    return when (sort) {
        PaperSort.DEFAULT -> matches
        PaperSort.NEWEST -> matches.sortedByDescending { publicationInstant(it.date) }
        PaperSort.UPVOTES -> matches.sortedWith(compareByDescending<DiscoverEntry> { it.upvotes ?: -1 }
            .thenByDescending { publicationInstant(it.date) })
    }
}

internal enum class BlogCategory { ALL, COMMUNITY, CHANGELOG }

internal fun browseBlog(
    entries: List<DiscoverEntry>, query: String, oldestFirst: Boolean,
    category: BlogCategory = BlogCategory.ALL, tag: String = ""
): List<DiscoverEntry> {
    val terms = query.trim().split(Regex("\\s+")).filter(String::isNotBlank)
    val matching = entries.filter { entry ->
        val text = "${entry.title} ${entry.authors} ${entry.id} ${entry.tags.joinToString(" ")}"
        val categoryMatches = when (category) {
            BlogCategory.ALL -> true
            BlogCategory.COMMUNITY -> entry.community
            BlogCategory.CHANGELOG -> entry.changelog
        }
        categoryMatches && (tag.isBlank() || tag in entry.tags) && terms.all { text.contains(it, ignoreCase = true) }
    }
    return if (oldestFirst) matching.sortedBy { publicationInstant(it.date) ?: Instant.MAX }
    else matching.sortedByDescending { publicationInstant(it.date) }
}


internal fun publicationInstant(value: String): Instant? =
    runCatching { Instant.parse(value) }.getOrNull()
        ?: runCatching { LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC) }.getOrNull()

internal fun publicationDate(value: String, locale: Locale): String? = publicationInstant(value)?.let {
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        .format(it.atOffset(ZoneOffset.UTC).toLocalDate())
}
