package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
