package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.inference.runtime.ChatSegment
import com.ai.tinymodels.core.inference.runtime.ThinkingOutputSeparator
import com.ai.tinymodels.domain.model.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatBubblePolicyTest {
    private val stream = UiChatMessage("m", isUser = false, text = "", isStreaming = true)

    @Test
    fun `preparing does not pretend that a model is thinking`() {
        for (visible in listOf(true, false)) {
            assertEquals(BubbleStatus.PREPARING, ChatBubblePolicy.content(stream, visible).status)
            assertEquals(
                BubbleStatus.BROWSING,
                ChatBubblePolicy.content(stream, visible, ReplyPhase.SEARCHING).status
            )
        }
    }

    @Test
    fun `photo progress shows only until the answer starts`() {
        val reading = stream.copy(photoPercent = 40)
        assertEquals(40, ChatBubblePolicy.content(reading, true, ReplyPhase.PREPARING).photoPercent)
        assertNull(ChatBubblePolicy.content(reading.copy(text = "A cat"), true, ReplyPhase.RESPONDING).photoPercent)
        assertNull(ChatBubblePolicy.content(reading.copy(isStreaming = false, isInterrupted = true), true).photoPercent)
    }

    @Test
    fun `a direct answer streams immediately even with no reasoning marker`() {
        val direct = stream.copy(text = "A direct answer")
        for (visible in listOf(true, false)) {
            val expected = ChatMessageContent(thinking = "", answer = direct.text)
            assertEquals(expected, ChatBubblePolicy.content(direct, visible))
            assertEquals(expected, ChatBubblePolicy.content(direct.copy(isStreaming = false), visible))
        }
    }

    @Test
    fun `hidden thinking never leaks while streaming interrupted or answerless`() {
        val reasoning = stream.copy(thinking = "private reasoning")
        for (message in listOf(
            reasoning,
            reasoning.copy(isStreaming = false),
            reasoning.copy(isStreaming = false, isInterrupted = true)
        )) {
            val content = ChatBubblePolicy.content(message, showThinking = false)
            assertEquals("", content.thinking)
            assertEquals("", content.answer)
            assertEquals(
                when {
                    message.isStreaming -> BubbleStatus.THINKING
                    message.isInterrupted -> BubbleStatus.INTERRUPTED
                    else -> BubbleStatus.NO_ANSWER
                },
                content.status
            )
        }
    }

    @Test
    fun `observed phase takes priority over stale reasoning across tools and interleaved output`() {
        val mixed = stream.copy(text = "Start", thinking = "notes")
        val phases = mapOf(
            ReplyPhase.THINKING to BubbleStatus.THINKING,
            ReplyPhase.SEARCHING to BubbleStatus.BROWSING,
            ReplyPhase.PREPARING to BubbleStatus.PREPARING,
            ReplyPhase.RESPONDING to BubbleStatus.DETAILS
        )
        for ((phase, status) in phases) {
            val content = ChatBubblePolicy.content(mixed, showThinking = true, activePhase = phase)
            assertEquals(ChatMessageContent("notes", "Start", status), content)
        }
        val hidden = ChatBubblePolicy.content(mixed, showThinking = false, activePhase = ReplyPhase.RESPONDING)
        assertEquals(ChatMessageContent("", "Start"), hidden)
    }

    @Test
    fun `interrupted partial answers remain readable and never animate after reopening`() {
        val partial = stream.copy(
            text = "Partial", thinking = "notes", isStreaming = false, isInterrupted = true
        )
        assertEquals(
            ChatMessageContent("notes", "Partial", BubbleStatus.INTERRUPTED),
            ChatBubblePolicy.content(partial, true, ReplyPhase.THINKING)
        )
        assertEquals(
            ChatMessageContent("", "Partial", BubbleStatus.INTERRUPTED),
            ChatBubblePolicy.content(partial, false)
        )
    }

    @Test
    fun `ending after thinking without a final answer is not an endless spinner`() {
        val ended = stream.copy(thinking = "notes", isStreaming = false)
        assertEquals(
            ChatMessageContent("notes", "", BubbleStatus.NO_ANSWER),
            ChatBubblePolicy.content(ended, true)
        )
    }

    @Test
    fun `live reply and reloaded reply render identically`() {
        val chunk = ThinkingOutputSeparator.parse("preamble\n\n<think>reason</think>\n\nanswer")
        val live = stream.copy(
            text = chunk.answer, thinking = chunk.thinking, segments = chunk.segments
        )
        val persisted = ChatMessageMapping.toUi(
            ChatMessage(
                id = "m", chatId = "c", role = ChatMessage.Role.ASSISTANT,
                content = chunk.answer, thinking = chunk.thinking, createdAt = 1L,
                isComplete = true, tokenCount = 1
            )
        )
        val expected = ChatMessageContent("preamble\n\nreason", "answer", BubbleStatus.DETAILS)
        assertEquals(expected, ChatBubblePolicy.content(live, true))
        assertEquals(expected, ChatBubblePolicy.content(persisted, true))
    }

    @Test
    fun `finished output uses canonical fields not current mode or stale segments`() {
        val message = stream.copy(
            isStreaming = false, text = "answer", thinking = "canonical",
            segments = listOf(ChatSegment(ChatSegment.Type.THINKING, "stale"))
        )
        assertEquals(
            ChatMessageContent("canonical", "answer", BubbleStatus.DETAILS),
            ChatBubblePolicy.content(message, true)
        )
        assertNull(ChatBubblePolicy.content(message, false).status)
    }

    @Test
    fun `collapsed and hidden details are never mounted in accessibility tree`() {
        val content = ChatBubblePolicy.content(stream.copy(thinking = "notes"), true)
        assertNull(content.expandedText(expanded = false))
        assertEquals("notes", content.expandedText(expanded = true))
        val hidden = ChatBubblePolicy.content(stream.copy(thinking = "notes"), false)
        assertNull(hidden.expandedText(expanded = true))
    }
}
