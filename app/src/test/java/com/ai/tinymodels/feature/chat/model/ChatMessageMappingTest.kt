package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.ChatMessage
import com.ai.tinymodels.domain.model.WebSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ChatMessageMappingTest {

    @Test
    fun `incomplete persisted assistant message is not streaming and keeps sources`() {
        val source = WebSearchResult(
            title = "Example",
            url = "https://example.com",
            snippet = "snippet",
            query = "query"
        )
        val message = ChatMessage(
            id = "assistant-1",
            chatId = "chat-1",
            role = ChatMessage.Role.ASSISTANT,
            content = "partial answer",
            tokenCount = 2,
            createdAt = 1234L,
            isComplete = false,
            webSearchSources = listOf(source)
        )

        val ui = ChatMessageMapping.toUi(message)

        assertFalse(ui.isStreaming)
        assertEquals(true, ui.isInterrupted)
        assertEquals(1234L, ui.timestamp)
        assertEquals("partial answer", ui.text)
        assertEquals(listOf(source), ui.webSearchSources)
    }
}
