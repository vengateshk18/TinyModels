package com.ai.tinymodels.feature.chat

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRoomSurfaceContractTest {
    private val chat = File("src/main/java/com/ai/tinymodels/feature/chat")

    @Test fun chatRoomUsesTheSameMaterialToolbarSizingAsHistory() {
        val room = chat.resolve("components/ChatRoomTopBar.kt").readText()
        assertTrue("Room toolbar must follow Material 3's TopAppBar content height", "TopAppBarDefaults.TopAppBarExpandedHeight" in room)
        assertTrue("Room toolbar must use the same safe insets", "TopAppBarDefaults.windowInsets" in room)
    }

    @Test fun searchProgressGoesToTheToolbarWithoutASecondStatusRow() {
        val room = chat.resolve("ChatRoomScreen.kt").readText()
        assertTrue("searching = webSearchQuery != null" in room)
        assertFalse("The search query belongs in activity, not a duplicate row", "SearchingWebRow(" in room)
    }
}
