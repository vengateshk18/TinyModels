package com.ai.tinymodels.core.inference.tools

import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptToolRunnerTest {
    private class RecordingTool(
        override val spec: ToolSpec,
        private val reply: (Map<String, String>) -> String
    ) : ChatTool {
        val calls = mutableListOf<Map<String, String>>()
        override suspend fun run(arguments: Map<String, String>): String {
            calls += arguments
            return reply(arguments)
        }
    }

    /** Streams each scripted round a few characters at a time, honouring stop requests. */
    private class ScriptedRounds(private vararg val rounds: String) : PromptToolRunner.Round {
        val extras = mutableListOf<List<PromptMessage>>()
        val stoppedEarly = mutableListOf<Boolean>()
        override suspend fun generate(extra: List<PromptMessage>, onText: (String) -> Boolean): String {
            val text = rounds[extras.size]
            extras += extra
            val sent = StringBuilder()
            for (piece in text.chunked(3)) {
                sent.append(piece)
                if (onText(sent.toString())) {
                    stoppedEarly += sent.length < text.length
                    return sent.toString()
                }
            }
            stoppedEarly += false
            return sent.toString()
        }
    }

    private val calculator = RecordingTool(
        ToolSpec("calculator", "Exact math.", listOf(ToolParameter("expression", "Math to do")))
    ) { "${it["expression"]} = 84" }

    private val plain: (String) -> ChatStreamChunk = { ChatStreamChunk.fromAnswer(it) }

    @Test fun aReplyWithoutAToolCallStreamsUnchanged() = runBlocking {
        val rounds = ScriptedRounds("Hello there, friend.")
        val shown = mutableListOf<String>()
        val final = PromptToolRunner(listOf(calculator)).run(rounds, plain) { shown += it.answer }

        assertEquals("Hello there, friend.", final.answer)
        assertEquals(listOf(emptyList<PromptMessage>()), rounds.extras)
        assertTrue(shown.size > 2)
        assertEquals("Hello there, friend.", shown.last())
        assertTrue(calculator.calls.isEmpty())
    }

    @Test fun aToolCallRunsTheToolAndFeedsTheResultIntoTheNextRound() = runBlocking {
        val call = "<tool_call>{\"name\":\"calculator\",\"arguments\":{\"expression\":\"12*7\"}}</tool_call>"
        val rounds = ScriptedRounds("$call and some trailing words the model kept writing", "12 times 7 is 84.")
        val shown = mutableListOf<String>()
        val final = PromptToolRunner(listOf(calculator)).run(rounds, plain) { shown += it.answer }

        assertEquals(listOf(mapOf("expression" to "12*7")), calculator.calls)
        assertEquals("12 times 7 is 84.", final.answer)
        // Generation stops as soon as the call is complete.
        assertTrue(rounds.stoppedEarly.first())
        val second = rounds.extras[1]
        assertEquals(PromptMessage(PromptMessage.Role.ASSISTANT, PromptToolProtocol.callText(ToolCallRequest("calculator", mapOf("expression" to "12*7")))), second[0])
        assertEquals(PromptMessage.Role.USER, second[1].role)
        assertTrue(second[1].content.contains("12*7 = 84"))
        // The raw call is never shown to the user.
        assertFalse(shown.any { it.contains("tool_call") })
    }

    @Test fun longToolResultsAreCutToTheLimit() = runBlocking {
        val noisy = RecordingTool(ToolSpec("device_snapshot", "Status.", emptyList())) { "x".repeat(5_000) }
        val rounds = ScriptedRounds("<tool_call>{\"name\":\"device_snapshot\"}</tool_call>", "Done.")
        PromptToolRunner(listOf(noisy), maxResultChars = 100).run(rounds, plain) {}

        val result = rounds.extras[1][1].content
        assertTrue(result.contains("x".repeat(100)))
        assertFalse(result.contains("x".repeat(101)))
    }

    @Test fun aFailingToolStillLetsTheModelAnswer() = runBlocking {
        val broken = RecordingTool(ToolSpec("device_snapshot", "Status.", emptyList())) { error("sensor offline") }
        val rounds = ScriptedRounds("<tool_call>{\"name\":\"device_snapshot\"}</tool_call>", "I could not read it.")
        val final = PromptToolRunner(listOf(broken)).run(rounds, plain) {}

        assertTrue(rounds.extras[1][1].content.contains("failed"))
        assertEquals("I could not read it.", final.answer)
    }

    @Test fun anInvalidCallIsExplainedToTheModel() = runBlocking {
        val rounds = ScriptedRounds("<tool_call>{\"name\":\"send_email\"}</tool_call>", "Sorry, I can't send email.")
        val final = PromptToolRunner(listOf(calculator)).run(rounds, plain) {}

        assertTrue(rounds.extras[1][1].content.contains("send_email"))
        assertEquals("Sorry, I can't send email.", final.answer)
        assertTrue(calculator.calls.isEmpty())
    }

    @Test fun theModelCannotCallToolsForever() = runBlocking {
        val call = "<tool_call>{\"name\":\"calculator\",\"arguments\":{\"expression\":\"1+1\"}}</tool_call>"
        val rounds = ScriptedRounds(call, call, call)
        val final = PromptToolRunner(listOf(calculator), maxToolCalls = 2).run(rounds, plain) {}

        assertEquals(2, calculator.calls.size)
        assertTrue(rounds.extras[2][3].content.contains("Answer the user now"))
        // The third call is not run and its markup is never shown.
        assertEquals("", final.answer)
    }

    @Test fun thinkingFromToolRoundsIsKept() = runBlocking {
        val withThinking: (String) -> ChatStreamChunk = { raw ->
            val thinking = raw.substringBefore('|', "")
            ChatStreamChunk(answer = raw.substringAfter('|'), thinking = thinking)
        }
        val rounds = ScriptedRounds(
            "need math|<tool_call>{\"name\":\"calculator\",\"arguments\":{\"expression\":\"6*7\"}}</tool_call>",
            "got it|It is 42."
        )
        val final = PromptToolRunner(listOf(calculator)).run(rounds, withThinking) {}

        assertEquals("It is 42.", final.answer)
        assertTrue(final.thinking.contains("need math"))
        assertTrue(final.thinking.contains("got it"))
    }
}
