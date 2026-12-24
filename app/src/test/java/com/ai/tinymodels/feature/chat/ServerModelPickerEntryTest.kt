package com.ai.tinymodels.feature.chat

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerModelPickerEntryTest {
    @Test
    fun modelControlsKeepTheirNormalEntryAndUseTheServerLock() {
        val feature = File("src/main/java/com/ai/tinymodels/feature")
        for (screen in listOf("chat/ChatRoomScreen.kt", "chat/ChatScreen.kt", "chat/voice/VoiceModeScreen.kt", "games/GameSetupKit.kt")) {
            val source = feature.resolve(screen).readText()
            assertTrue("$screen must route the selector tap through the server lock", "serverAwareModelPicker(" in source)
            assertFalse("$screen still has a separate server model label", "ServerModelLabel(" in source)
        }
        assertFalse(
            "Game titles should show queue status without a separate server model label",
            "games_server_playing" in feature.resolve("games/GameServerUi.kt").readText()
        )
    }
}
