package com.ai.tinymodels.feature.chat.model

/** Minimal view of a visible lazy-list item, kept free of Compose types for tests. */
data class ChatVisibleItem(
    val index: Int,
    val offset: Int
)

object ChatScrollAnchorPolicy {
    fun anchorOffset(itemIndex: Int, visibleItems: List<ChatVisibleItem>): Int? =
        visibleItems.firstOrNull { it.index == itemIndex }?.offset
}
