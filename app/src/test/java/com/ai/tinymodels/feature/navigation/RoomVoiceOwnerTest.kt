package com.ai.tinymodels.feature.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomVoiceOwnerTest {
    @Test fun eitherChatRoomRouteCanOwnItsVoiceScreen() {
        assertTrue(Routes.isVoiceRoomOwner(Routes.CHAT_ROOM))
        assertTrue(Routes.isVoiceRoomOwner(Routes.CHAT_ROOM_WITH_PREF))
    }

    @Test fun standaloneAndUnrelatedDestinationsDoNotBecomeRoomOwners() {
        assertFalse(Routes.isVoiceRoomOwner(null))
        assertFalse(Routes.isVoiceRoomOwner(Routes.VOICE_MODE))
        assertFalse(Routes.isVoiceRoomOwner(Routes.MODELS))
    }
}
