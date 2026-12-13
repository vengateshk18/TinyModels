package com.ai.tinymodels.feature.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLockWidgetPrivacyTest {
    @Test
    fun `app lock keeps the chat title and id off the home screen`() {
        val state = WidgetStateResolver.resolve(
            downloadedModelCount = 2,
            lastChatTitle = "Private conversation",
            lastChatId = "chat-id",
            appLockEnabled = true
        )
        assertEquals(WidgetUiState(WidgetDisplayState.READY, downloadedModelCount = 2), state)
    }
}
