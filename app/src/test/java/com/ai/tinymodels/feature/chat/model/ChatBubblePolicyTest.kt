package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.inference.runtime.ChatSegment
import com.ai.tinymodels.core.inference.runtime.ThinkingOutputSeparator
import com.ai.tinymodels.domain.model.ChatMessage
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
    fun `live reply and reloaded reply render identically`() {
        // Regression: the runtime used to keep preamble text in `answer` while
        // the bubble folded it into `thinking`, so the preamble jumped blocks
        // once the message was persisted and read back from Room.
        val chunk = ThinkingOutputSeparator.parse(
            "preamble\n\n<think>reason</think>\n\nanswer"
        )
        val live = UiChatMessage(
            id = "m",
            isUser = false,
            text = chunk.answer,
            thinking = chunk.thinking,
            segments = chunk.segments
        )
        val persisted = ChatMessageMapping.toUi(
            ChatMessage(
                id = "m",
                chatId = "c",
                role = ChatMessage.Role.ASSISTANT,
                content = chunk.answer,
                thinking = chunk.thinking,
                createdAt = 1L,
                isComplete = true,
                tokenCount = 1
            )
        )

        val expected = ChatMessageContent(
            thinking = "preamble\n\nreason",
            answer = "answer"
        )
        assertEquals(expected, ChatBubblePolicy.content(live, showThinking = true, modelThinking = true))
        assertEquals(expected, ChatBubblePolicy.content(persisted, showThinking = true, modelThinking = true))
    }

    @Test
    fun `renders the canonical thinking field rather than stale segments`() {
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "answer",
            thinking = "canonical",
            segments = listOf(
                ChatSegment(ChatSegment.Type.THINKING, "stale"),
                ChatSegment(ChatSegment.Type.ANSWER, "answer")
            )
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = true,
            modelThinking = true
        )

        assertEquals("canonical", content.thinking)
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

    @Test
    fun `blank answer keeps thinking visible even when thinking is hidden`() {
        // Stopping mid-reasoning leaves an answer-less message. Hiding the only
        // text the model produced would render an empty, uncopyable bubble.
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "",
            thinking = "still reasoning"
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = false,
            modelThinking = true
        )

        assertEquals("still reasoning", content.thinking)
        assertEquals("", content.answer)
    }

    @Test
    fun `blank answer keeps thinking visible in answer-only mode`() {
        val message = UiChatMessage(
            id = "m",
            isUser = false,
            text = "",
            thinking = "still reasoning"
        )

        val content = ChatBubblePolicy.content(
            message,
            showThinking = true,
            modelThinking = false
        )

        assertEquals("still reasoning", content.thinking)
        assertEquals("", content.answer)
    }
}
