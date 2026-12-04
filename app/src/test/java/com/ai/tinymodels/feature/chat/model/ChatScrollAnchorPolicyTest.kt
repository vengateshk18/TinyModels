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
    fun `follows the newest message only while the reader is near the bottom`() {
        assertTrue(
            ChatScrollAnchorPolicy.shouldFollowNewest(
                hasMessages = true,
                isScrollInProgress = false,
                firstVisibleItemIndex = 0
            )
        )
        assertTrue(
            ChatScrollAnchorPolicy.shouldFollowNewest(
                hasMessages = true,
                isScrollInProgress = false,
                firstVisibleItemIndex = 2
            )
        )
        assertFalse(
            ChatScrollAnchorPolicy.shouldFollowNewest(
                hasMessages = true,
                isScrollInProgress = false,
                firstVisibleItemIndex = 3
            )
        )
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
}
