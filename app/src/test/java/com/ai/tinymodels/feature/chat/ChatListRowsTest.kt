package com.ai.tinymodels.feature.chat

import com.ai.tinymodels.feature.chat.model.ChatListItem
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatListRowsTest {
    private fun chat(name: String, pinned: Boolean = false) = mockk<ChatListItem> {
        every { id } returns name
        every { isPinned } returns pinned
    }

    private fun keys(pinned: Int, recent: Int) = chatListRows(
        List(pinned) { chat("p$it", pinned = true) } + List(recent) { chat("r$it") }
    ).map { it.key }

    @Test fun `an empty list has no ad`() = assertEquals(emptyList<String>(), keys(0, 0))

    @Test fun `a short list has one ad after its last chat`() =
        assertEquals(listOf("r0", "r1", "native-ad"), keys(0, 2))

    @Test fun `a long list has one ad after the fourth chat`() =
        assertEquals(listOf("r0", "r1", "r2", "r3", "native-ad", "r4", "r5"), keys(0, 6))

    @Test fun `pinned chats count and headers do not`() = assertEquals(
        listOf("header-pinned", "p0", "p1", "header-recent", "r0", "r1", "native-ad", "r2"), keys(2, 3)
    )

    @Test fun `an ad between sections stays above the next header`() = assertEquals(
        listOf("header-pinned", "p0", "p1", "p2", "p3", "native-ad", "header-recent", "r0"), keys(4, 1)
    )
}
