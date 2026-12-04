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

        // Interleaved answer blocks are separate paragraphs; gluing them would
        // render "answer 1answer 2" and corrupt the persisted message.
        assertEquals("answer 1\n\nanswer 2", result.answer)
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
    fun `text before the first think block folds into thinking`() {
        // Models sometimes emit a lead-in before opening their reasoning block.
        // It is reasoning, not answer: the answer must stay empty of preamble so
        // live rendering and the persisted message agree.
        val result = ThinkingOutputSeparator.parse("preamble<think>reason</think>answer")

        assertEquals("answer", result.answer)
        assertEquals("preamble\n\nreason", result.thinking)
        assertEquals(
            listOf(
                ChatSegment(ChatSegment.Type.ANSWER, "preamble"),
                ChatSegment(ChatSegment.Type.THINKING, "reason"),
                ChatSegment(ChatSegment.Type.ANSWER, "answer")
            ),
            result.segments
        )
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

    @Test
    fun `partial opening tag at end of stream is not shown as answer`() {
        for (partial in listOf("<", "<t", "<thi", "<think")) {
            val result = ThinkingOutputSeparator.parse("Hello there $partial")
            assertEquals("partial=$partial", "Hello there", result.answer.ifEmpty { result.thinking }.trim())
            assertEquals("partial=$partial", false, (result.answer + result.thinking).contains("<"))
        }
    }

    @Test
    fun `partial closing tag at end of thinking is not shown as thinking`() {
        for (partial in listOf("<", "</", "</thi", "</think")) {
            val result = ThinkingOutputSeparator.parse("<think>Reasoning here$partial")
            assertEquals("partial=$partial", "Reasoning here", result.thinking)
            assertEquals("partial=$partial", "", result.answer)
        }
    }

    @Test
    fun `a genuine less-than sign mid-text is kept`() {
        val result = ThinkingOutputSeparator.parse("Use a < b when sorting")
        assertEquals("Use a < b when sorting", result.answer)
    }

    @Test
    fun `open thinking treats streamed text without any tag as reasoning`() {
        val result = ThinkingOutputSeparator.parse("Okay, the user wants a greeting", openThinking = true)

        assertEquals("", result.answer)
        assertEquals("Okay, the user wants a greeting", result.thinking)
    }

    @Test
    fun `open thinking splits at the close tag once it arrives`() {
        val result = ThinkingOutputSeparator.parse("Reason first.</think>\n\nHello!", openThinking = true)

        assertEquals("Hello!", result.answer)
        assertEquals("Reason first.", result.thinking)
    }

    @Test
    fun `open thinking defers to an explicit opening tag`() {
        val result = ThinkingOutputSeparator.parse("<think>Plan</think>Done", openThinking = true)

        assertEquals("Done", result.answer)
        assertEquals("Plan", result.thinking)
    }

    @Test
    fun `without open thinking plain text stays the answer`() {
        val result = ThinkingOutputSeparator.parse("Just an answer")

        assertEquals("Just an answer", result.answer)
        assertEquals("", result.thinking)
    }
}
