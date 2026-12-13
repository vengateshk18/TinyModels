package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins the item-top anchor used when the thinking block expands or collapses. */
class ChatScrollAnchorPolicyTest {

    @Test
    fun `returns the visible item offset`() {
        val items = listOf(
            ChatVisibleItem(index = 0, offset = 120),
            ChatVisibleItem(index = 1, offset = 40)
        )

        assertEquals(120, ChatScrollAnchorPolicy.anchorOffset(itemIndex = 0, visibleItems = items))
    }

    @Test
    fun `returns null when the item is not visible`() {
        val items = listOf(ChatVisibleItem(index = 0, offset = 120))

        assertNull(ChatScrollAnchorPolicy.anchorOffset(itemIndex = 2, visibleItems = items))
    }

    @Test
    fun `follows the newest message while pinned to the bottom`() {
        assertTrue(
            ChatScrollAnchorPolicy.shouldFollowNewest(
                hasMessages = true,
                isScrollInProgress = false,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 0
            )
        )
    }

    @Test
    fun `scrolling up inside the streaming message stops following`() {
        // The newest message is one very tall item: scrolling up within it keeps
        // index 0, so only the scroll offset reveals that the reader left the bottom.
        assertFalse(
            ChatScrollAnchorPolicy.shouldFollowNewest(
                hasMessages = true,
                isScrollInProgress = false,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 600
            )
        )
    }

    @Test
    fun `a tiny offset still counts as the bottom`() {
        assertTrue(
            ChatScrollAnchorPolicy.shouldFollowNewest(
                hasMessages = true,
                isScrollInProgress = false,
                firstVisibleItemIndex = 0,
                firstVisibleItemScrollOffset = 20
            )
        )
    }

    @Test
    fun `reading older messages never follows`() {
        for (index in 1..3) {
            assertFalse(
                ChatScrollAnchorPolicy.shouldFollowNewest(
                    hasMessages = true,
                    isScrollInProgress = false,
                    firstVisibleItemIndex = index,
                    firstVisibleItemScrollOffset = 0
                )
            )
        }
    }

    @Test
    fun `sending a message jumps to the newest even when scrolled up`() {
        assertTrue(ChatScrollAnchorPolicy.shouldJumpToNewest(previousCount = 4, count = 6, addedIncludesUser = true))
        assertFalse(ChatScrollAnchorPolicy.shouldJumpToNewest(previousCount = 4, count = 4, addedIncludesUser = true))
    }

    @Test
    fun `a regenerated reply alone does not jump`() {
        assertFalse(ChatScrollAnchorPolicy.shouldJumpToNewest(previousCount = 5, count = 6, addedIncludesUser = false))
    }

    @Test
    fun `a streaming update alone does not jump`() {
        assertFalse(ChatScrollAnchorPolicy.shouldJumpToNewest(previousCount = 5, count = 5, addedIncludesUser = false))
    }

    @Test
    fun `collapsing moves the list up by exactly how far the header sank`() {
        // Header was 900px above the bottom; after collapse the item is shorter
        // and the header sits 500px above it. Scroll by -400 to put it back.
        val before = ChatScrollAnchorPolicy.topDistance(offset = 0, size = 900)
        val after = ChatScrollAnchorPolicy.topDistance(offset = 0, size = 500)

        assertEquals(-400, ChatScrollAnchorPolicy.holdHeaderDelta(before, after))
    }

    @Test
    fun `expanding scrolls the other way`() {
        val before = ChatScrollAnchorPolicy.topDistance(offset = 100, size = 300)
        val after = ChatScrollAnchorPolicy.topDistance(offset = 100, size = 700)

        assertEquals(400, ChatScrollAnchorPolicy.holdHeaderDelta(before, after))
    }

    @Test
    fun `no correction when nothing moved`() {
        assertEquals(0, ChatScrollAnchorPolicy.holdHeaderDelta(500, 500))
    }

    @Test
    fun `reader above the bottom is compensated for the streaming message growing`() {
        assertEquals(80, ChatScrollAnchorPolicy.growthCompensation(atBottom = false, previousSize = 1000, newSize = 1080))
    }

    @Test
    fun `no compensation at the bottom or when the message shrinks`() {
        assertEquals(0, ChatScrollAnchorPolicy.growthCompensation(atBottom = true, previousSize = 1000, newSize = 1080))
        assertEquals(0, ChatScrollAnchorPolicy.growthCompensation(atBottom = false, previousSize = 1000, newSize = 900))
    }

    @Test
    fun `never follows while the reader is dragging`() {
        assertFalse(
            ChatScrollAnchorPolicy.shouldFollowNewest(
                hasMessages = true,
                isScrollInProgress = true,
                firstVisibleItemIndex = 0
            )
        )
    }

    @Test
    fun `jump affordance appears away from the bottom even within one long bubble`() {
        assertFalse(ChatScrollAnchorPolicy.showJumpToLatest(false, 0, 0, 56))
        assertFalse(ChatScrollAnchorPolicy.showJumpToLatest(true, 0, 56, 56))
        assertTrue(ChatScrollAnchorPolicy.showJumpToLatest(true, 0, 57, 56))
        assertTrue(ChatScrollAnchorPolicy.showJumpToLatest(true, 3, 0, 56))
    }
}
