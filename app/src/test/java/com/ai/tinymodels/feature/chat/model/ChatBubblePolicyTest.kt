package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.inference.runtime.ChatSegment
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pins the initial placeholder and the streaming thinking/answer split. */
class ChatBubblePolicyTest {

    @Test
    fun `thinking mode starts with a plain placeholder`() {
        assertEquals(
            ChatBlockStyle.THINKING_PLAIN,
            ChatBubblePolicy.initialStyle(modelThinking = true)
        )
    }

    @Test
    fun `answer mode starts with a card placeholder`() {
        assertEquals(
            ChatBlockStyle.ANSWER_CARD,
            ChatBubblePolicy.initialStyle(modelThinking = false)
        )
    }

    @Test
    fun `thinking mode streams pre-thinking text as plain thinking`() {
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "let me reason",
            isStreaming = true
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = true,
            modelThinking = true
        )

        assertEquals("let me reason", content.thinking)
        assertEquals("", content.answer)
    }

    @Test
    fun `thinking mode keeps preamble in thinking and answer in the card`() {
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "preambleanswer",
            thinking = "reason",
            isStreaming = true,
            segments = listOf(
                ChatSegment(ChatSegment.Type.ANSWER, "preamble"),
                ChatSegment(ChatSegment.Type.THINKING, "reason"),
                ChatSegment(ChatSegment.Type.ANSWER, "answer")
            )
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = true,
            modelThinking = true
        )

        assertEquals("preamble\n\nreason", content.thinking)
        assertEquals("answer", content.answer)
    }

    @Test
    fun `thinking mode moves a direct answer to the card when the stream ends`() {
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "answer",
            isStreaming = false
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = true,
            modelThinking = true
        )

        assertEquals("", content.thinking)
        assertEquals("answer", content.answer)
    }

    @Test
    fun `answer mode ignores thinking segments`() {
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "answer",
            thinking = "reason",
            segments = listOf(
                ChatSegment(ChatSegment.Type.THINKING, "reason"),
                ChatSegment(ChatSegment.Type.ANSWER, "answer")
            )
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = true,
            modelThinking = false
        )

        assertEquals("", content.thinking)
        assertEquals("answer", content.answer)
    }

    @Test
    fun `hiding thinking still returns the answer`() {
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "answer",
            thinking = "reason",
            segments = listOf(
                ChatSegment(ChatSegment.Type.THINKING, "reason"),
                ChatSegment(ChatSegment.Type.ANSWER, "answer")
            )
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = false,
            modelThinking = true
        )

        assertEquals("", content.thinking)
        assertEquals("answer", content.answer)
    }

    @Test
    fun `hiding thinking drops provisional pre-thinking text`() {
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "let me reason",
            isStreaming = true
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = false,
            modelThinking = true
        )

        assertEquals("", content.thinking)
        assertEquals("", content.answer)
    }
}
