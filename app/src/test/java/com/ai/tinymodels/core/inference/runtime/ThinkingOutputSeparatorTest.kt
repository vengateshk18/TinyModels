package com.ai.tinymodels.core.inference.runtime

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkingOutputSeparatorTest {

    @Test
    fun `plain text becomes single answer segment`() {
        val result = ThinkingOutputSeparator.parse("Hello world")

        assertEquals("Hello world", result.answer)
        assertEquals("", result.thinking)
        assertEquals(
            listOf(ChatSegment(ChatSegment.Type.ANSWER, "Hello world")),
            result.segments
        )
    }

    @Test
    fun `single think block is separated from answer`() {
        val result = ThinkingOutputSeparator.parse("<think>reasoning</think>final answer")

        assertEquals("final answer", result.answer)
        assertEquals("reasoning", result.thinking)
        assertEquals(
            listOf(
                ChatSegment(ChatSegment.Type.THINKING, "reasoning"),
                ChatSegment(ChatSegment.Type.ANSWER, "final answer")
            ),
            result.segments
        )
    }

    @Test
    fun `multiple thinking and answer segments preserve order`() {
        val raw = "<think>step 1</think>answer 1<think>step 2</think>answer 2"
        val result = ThinkingOutputSeparator.parse(raw)

        assertEquals("answer 1answer 2", result.answer)
        assertEquals("step 1\n\nstep 2", result.thinking)
        assertEquals(
            listOf(
                ChatSegment(ChatSegment.Type.THINKING, "step 1"),
                ChatSegment(ChatSegment.Type.ANSWER, "answer 1"),
                ChatSegment(ChatSegment.Type.THINKING, "step 2"),
                ChatSegment(ChatSegment.Type.ANSWER, "answer 2")
            ),
            result.segments
        )
    }

    @Test
    fun `unclosed think block is treated as thinking`() {
        val result = ThinkingOutputSeparator.parse("<think>still thinking")

        assertEquals("", result.answer)
        assertEquals("still thinking", result.thinking)
        assertEquals(
            listOf(ChatSegment(ChatSegment.Type.THINKING, "still thinking")),
            result.segments
        )
    }

    @Test
    fun `empty think block is ignored`() {
        val result = ThinkingOutputSeparator.parse("<think></think>answer")

        assertEquals("answer", result.answer)
        assertEquals("", result.thinking)
        assertEquals(
            listOf(ChatSegment(ChatSegment.Type.ANSWER, "answer")),
            result.segments
        )
    }

    @Test
    fun `think tags with surrounding whitespace are trimmed from segment text`() {
        val result = ThinkingOutputSeparator.parse("<think>\n  reasoning  \n</think>\n\nanswer")

        assertEquals("answer", result.answer)
        assertEquals("reasoning", result.thinking)
    }

    @Test
    fun `missing opening think tag treats prefix before close tag as thinking`() {
        val raw = "Okay, so I should reason first.</think>\n\nHello! How can I assist you today?"
        val result = ThinkingOutputSeparator.parse(raw)

        assertEquals("Hello! How can I assist you today?", result.answer)
        assertEquals("Okay, so I should reason first.", result.thinking)
        assertEquals(
            listOf(
                ChatSegment(ChatSegment.Type.THINKING, "Okay, so I should reason first."),
                ChatSegment(ChatSegment.Type.ANSWER, "Hello! How can I assist you today?")
            ),
            result.segments
        )
    }
}
