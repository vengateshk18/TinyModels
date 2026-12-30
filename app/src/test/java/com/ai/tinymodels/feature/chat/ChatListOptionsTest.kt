package com.ai.tinymodels.feature.chat

import com.ai.tinymodels.feature.chat.model.ChatListItem
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatListOptionsTest {
    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 12, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val now = at(30, 9)
    private fun chat(id: String, at: Long = now, title: String = id, count: Int = 1, pinned: Boolean = false, model: String? = "Gemma") =
        ChatListItem(id, title, null, at, "x/$model", count, pinned, model)
    private fun List<ChatListItem>.ids(options: ChatListOptions) = arranged(options, now, ZoneOffset.UTC, Locale.ENGLISH).map { it.id }

    @Test fun `newest first is the default and pinned chats stay on top in every order`() {
        val chats = listOf(chat("old", 1), chat("pin", 2, pinned = true), chat("new", 3))
        assertEquals(listOf("pin", "new", "old"), chats.ids(ChatListOptions()))
        assertEquals(listOf("pin", "old", "new"), chats.ids(ChatListOptions(ChatSort.OLDEST)))
    }

    @Test fun `titles sort like words and chats without a title come last`() {
        val chats = listOf(chat("1", title = ""), chat("2", title = "banana"), chat("3", title = "Éclair"), chat("4", title = "Apple"), chat("5", title = "fig"))
        assertEquals(listOf("4", "2", "3", "5", "1"), chats.ids(ChatListOptions(ChatSort.TITLE)))
    }

    @Test fun `longest puts most messages first and then the newest`() {
        val chats = listOf(chat("a", 1, count = 5), chat("b", 2, count = 5), chat("c", 3, count = 40))
        assertEquals(listOf("c", "b", "a"), chats.ids(ChatListOptions(ChatSort.LONGEST)))
    }

    @Test fun `periods count whole days with today included`() {
        val chats = listOf(chat("today", at(30, 0)), chat("yesterday", at(29, 23)), chat("six", at(24, 0)), chat("seven", at(23, 23)), chat("month", at(1, 0)), chat("older", at(1, 0) - 1))
        assertEquals(listOf("today"), chats.ids(ChatListOptions(period = ChatPeriod.TODAY)))
        assertEquals(listOf("today", "yesterday", "six"), chats.ids(ChatListOptions(period = ChatPeriod.WEEK)))
        assertEquals(listOf("today", "yesterday", "six", "seven", "month"), chats.ids(ChatListOptions(period = ChatPeriod.MONTH)))
    }

    @Test fun `filters work together`() {
        val chats = listOf(chat("a", pinned = true), chat("b", pinned = true, model = "Qwen"), chat("c"))
        assertEquals(listOf("a"), chats.ids(ChatListOptions(pinnedOnly = true, model = "Gemma")))
    }

    @Test fun `models are listed once with the most used first`() {
        val chats = listOf(chat("a", model = "Qwen"), chat("b"), chat("c"), chat("d", model = null))
        assertEquals(listOf("Gemma", "Qwen"), chatModels(chats))
    }

    @Test fun `the dot knows filters from sort and clearing filters keeps the sort`() {
        assertFalse(ChatListOptions().hasFilters || ChatListOptions().hasSort)
        assertTrue(ChatListOptions(ChatSort.TITLE).hasSort && !ChatListOptions(ChatSort.TITLE).hasFilters)
        for (it in listOf(ChatListOptions(pinnedOnly = true), ChatListOptions(period = ChatPeriod.WEEK), ChatListOptions(model = "Gemma"))) assertTrue(it.hasFilters)
        assertEquals(ChatListOptions(ChatSort.OLDEST), ChatListOptions(ChatSort.OLDEST, true, ChatPeriod.WEEK, "Gemma").withoutFilters())
    }
}
