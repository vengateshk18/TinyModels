package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.WebSearchResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageFooterPolicyTest {

    @Test
    fun `sources are shown for completed assistant messages with web sources`() {
        val message = UiChatMessage(
            id = "assistant-1",
            isUser = false,
            text = "answer",
            isStreaming = false,
            webSearchSources = listOf(
                WebSearchResult(title = "Example", url = "https://example.com", snippet = "")
            )
        )

        assertTrue(MessageFooterPolicy.canShowSources(message))
    }

    @Test
    fun `sources are hidden while streaming`() {
        val message = UiChatMessage(
            id = "assistant-1",
            isUser = false,
            text = "partial",
            isStreaming = true,
            webSearchSources = listOf(
                WebSearchResult(title = "Example", url = "https://example.com", snippet = "")
            )
        )

        assertFalse(MessageFooterPolicy.canShowSources(message))
    }
}
