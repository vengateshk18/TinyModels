package com.ai.tinymodels.feature.chat

import com.ai.tinymodels.feature.chat.model.ChatListItem
import java.text.Collator
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

internal enum class ChatSort { RECENT, OLDEST, TITLE, LONGEST }
internal enum class ChatPeriod(val days: Long?) { ANY(null), TODAY(1), WEEK(7), MONTH(30) }

/** How the chat list is filtered and ordered. Pinned chats stay on top whatever is chosen. */
internal data class ChatListOptions(
    val sort: ChatSort = ChatSort.RECENT,
    val pinnedOnly: Boolean = false,
    val period: ChatPeriod = ChatPeriod.ANY,
    val model: String? = null,
) {
    val hasFilters: Boolean get() = pinnedOnly || period != ChatPeriod.ANY || model != null
    val hasSort: Boolean get() = sort != ChatSort.RECENT
    fun withoutFilters() = ChatListOptions(sort)
}

internal fun List<ChatListItem>.arranged(
    options: ChatListOptions, now: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault(),
): List<ChatListItem> {
    // Whole days, so "last 7 days" does not lose a chat while the list is open.
    val since = options.period.days?.let { days ->
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(days - 1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    val order: Comparator<ChatListItem> = when (options.sort) {
        ChatSort.RECENT -> compareByDescending { it.updatedAt }
        ChatSort.OLDEST -> compareBy { it.updatedAt }
        ChatSort.TITLE -> compareBy<ChatListItem> { it.title.isBlank() }.thenBy(Collator.getInstance(locale)) { it.title.trim() }.thenByDescending { it.updatedAt }
        ChatSort.LONGEST -> compareByDescending<ChatListItem> { it.messageCount }.thenByDescending { it.updatedAt }
    }
    return filter { chat ->
        (!options.pinnedOnly || chat.isPinned) && (since == null || chat.updatedAt >= since) &&
            (options.model == null || chat.modelDisplayName == options.model)
    }.sortedWith(compareByDescending<ChatListItem> { it.isPinned }.then(order))
}

/** The models people can filter by, most used first. */
internal fun chatModels(chats: List<ChatListItem>): List<String> =
    chats.mapNotNull { it.modelDisplayName?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount()
        .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key }
