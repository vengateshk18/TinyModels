package com.ai.tinymodels.feature.chat.model

/** Minimal view of a visible lazy-list item, kept free of Compose types for tests. */
data class ChatVisibleItem(
    val index: Int,
    val offset: Int
)

object ChatScrollAnchorPolicy {
    fun anchorOffset(itemIndex: Int, visibleItems: List<ChatVisibleItem>): Int? =
        visibleItems.firstOrNull { it.index == itemIndex }?.offset

    /**
     * In the reversed chat list, index 0 is the newest message at the bottom.
     * Follow the stream only while the reader is already near that bottom and
     * not actively dragging, so reading older messages is never yanked away.
     */
    fun shouldFollowNewest(
        hasMessages: Boolean,
        isScrollInProgress: Boolean,
        firstVisibleItemIndex: Int,
        nearBottomThreshold: Int = 2
    ): Boolean =
        hasMessages &&
            !isScrollInProgress &&
            firstVisibleItemIndex <= nearBottomThreshold
}
