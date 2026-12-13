package com.ai.tinymodels.feature.chat.model

/** Minimal view of a visible lazy-list item, kept free of Compose types for tests. */
data class ChatVisibleItem(
    val index: Int,
    val offset: Int
)

object ChatScrollAnchorPolicy {
    fun anchorOffset(itemIndex: Int, visibleItems: List<ChatVisibleItem>): Int? =
        visibleItems.firstOrNull { it.index == itemIndex }?.offset

    /** How far (px) the newest item may sit above the bottom and still count as "at the bottom". */
    const val NEAR_BOTTOM_OFFSET_PX = 120

    /**
     * In the reversed chat list, index 0 is the newest message at the bottom.
     * Follow the stream only while the reader is pinned to that bottom and not
     * dragging. The newest reply is one very tall item, so scrolling up inside
     * it leaves the index at 0: the scroll offset is what shows the reader left.
     */
    fun shouldFollowNewest(
        hasMessages: Boolean,
        isScrollInProgress: Boolean,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int = 0,
        nearBottomOffsetPx: Int = NEAR_BOTTOM_OFFSET_PX
    ): Boolean =
        hasMessages && !isScrollInProgress &&
            !showJumpToLatest(true, firstVisibleItemIndex, firstVisibleItemScrollOffset, nearBottomOffsetPx)

    /** A long newest bubble can still be item zero after the reader has scrolled away. */
    fun showJumpToLatest(
        hasMessages: Boolean,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int,
        nearBottomOffsetPx: Int
    ): Boolean = hasMessages &&
        (firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > nearBottomOffsetPx)

    /** Sending a message always brings the reader to it, wherever they were. */
    fun shouldJumpToNewest(previousCount: Int, count: Int, addedIncludesUser: Boolean): Boolean =
        count > previousCount && addedIncludesUser

    /** Distance from the viewport bottom to an item's top edge (reversed list). */
    fun topDistance(offset: Int, size: Int): Int = offset + size

    /**
     * Scroll amount that keeps an item's top edge (the thinking header) where
     * it was after the item resized: the new distance minus the old one.
     */
    fun holdHeaderDelta(oldTopDistance: Int, newTopDistance: Int): Int =
        newTopDistance - oldTopDistance

    /**
     * Streamed text is appended at the bottom of the newest item, which is
     * anchored to the bottom, so everything above it drifts up as it grows.
     * A reader above the bottom is scrolled by the growth to stay put.
     */
    fun growthCompensation(atBottom: Boolean, previousSize: Int, newSize: Int): Int =
        if (atBottom) 0 else (newSize - previousSize).coerceAtLeast(0)
}
