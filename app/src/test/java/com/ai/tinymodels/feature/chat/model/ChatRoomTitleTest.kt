package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatRoomTitleTest {
    @Test fun displaysTheActiveChatsTitleInsteadOfTheModelName() {
        val state = ChatUiState(
            activeChatId = "resume",
            model = ModelChipState.Ready("model/other", "CPU"),
            chats = listOf(
                ChatListItem("other", "Other title", null, 0L),
                ChatListItem("resume", "Trip ideas in Tamil", null, 0L)
            )
        )
        assertEquals("Trip ideas in Tamil", state.roomTitle("New chat"))
    }

    @Test fun newLoadingAndUntitledChatsUseTheLocalizedFallback() {
        val state = ChatUiState(chats = listOf(ChatListItem("one", "   ", null, 0L)))
        for (id in listOf(null, "new", "not-loaded", "one")) {
            assertEquals("Neuer Chat", state.copy(activeChatId = id).roomTitle("Neuer Chat"))
        }
    }
}
