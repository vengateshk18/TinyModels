package com.ai.tinymodels.feature.chat

import com.ai.tinymodels.feature.chat.model.ChatListItem

/** Everything the chat list shows, in order, so scrolling and drawing agree on positions. */
internal sealed interface ChatListRow {
    val key: String

    data class Header(val pinned: Boolean) : ChatListRow {
        override val key = if (pinned) "header-pinned" else "header-recent"
    }

    data class Chat(val chat: ChatListItem) : ChatListRow {
        override val key: String get() = chat.id
    }

    data object Ad : ChatListRow {
        override val key = "native-ad"
    }
}

private const val CHATS_BEFORE_AD = 4

/** One ad per list: after the fourth chat, or after the last one in a shorter list. */
internal fun chatListRows(chats: List<ChatListItem>): List<ChatListRow> = buildList {
    val (pinned, recent) = chats.partition { it.isPinned }
    val adAfter = minOf(CHATS_BEFORE_AD, chats.size)
    var placed = 0
    fun addChats(section: List<ChatListItem>) = section.forEach { chat ->
        add(ChatListRow.Chat(chat))
        if (++placed == adAfter) add(ChatListRow.Ad)
    }
    if (pinned.isNotEmpty()) add(ChatListRow.Header(pinned = true))
    addChats(pinned)
    if (pinned.isNotEmpty() && recent.isNotEmpty()) add(ChatListRow.Header(pinned = false))
    addChats(recent)
}
