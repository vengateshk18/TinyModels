package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.ToolSpec
import com.dark.gguf_lib.GGMLEngine
import com.dark.gguf_lib.models.GenerationEvent
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GgufRoundBudgetTest {
    @get:Rule val folder = TemporaryFolder()

    private fun runtime() = mockk<GgufRuntime>().also { runtime ->
        coEvery { runtime.withEngineLock<Any?>(any()) } coAnswers { firstArg<suspend () -> Any?>().invoke() }
        coEvery { runtime.collectGenerationRound(any(), any()) } coAnswers {
            val onEvent = secondArg<(GenerationEvent) -> Boolean>()
            var stopped = false
            firstArg<Flow<GenerationEvent>>().collect { event ->
                if (!stopped) stopped = onEvent(event)
            }
        }
    }

    @Test fun oversizedSendIsRejectedWithoutDecodingOrRecordingIt() = runTest {
        val engine = mockk<GGMLEngine>(relaxed = true)
        every { engine.generateMultiTurnFlow(any(), any()) } returns emptyFlow()
        val session = GgufChatSession(engine, runtime(), SessionRequest(128, systemInstruction = "system"))
        val before = session.estimatedTokensInContext
        val failure = runCatching { session.send("x".repeat(1000)).collect() }.exceptionOrNull()
        assertTrue("must reject oversized prompt", failure is ContextBudgetExceededException)
        assertEquals(before, session.estimatedTokensInContext)
        verify(exactly = 0) { engine.generateMultiTurnFlow(any(), any()) }
    }

    @Test fun reopenedPhotoAndNewPhotoReachVisionInMessageOrder() = runTest {
        val first = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
        val second = folder.newFile().apply { writeBytes(byteArrayOf(2)) }
        val engine = mockk<GGMLEngine>(relaxed = true)
        every { engine.isVlmLoaded } returns true
        every { engine.getVlmDefaultMarker() } returns "<media>"
        val messages = io.mockk.slot<String>()
        val images = io.mockk.slot<List<ByteArray>>()
        every { engine.generateVlmFlow(capture(messages), capture(images), any(), any(), any(), any()) } returns emptyFlow()
        val session = GgufChatSession(engine, runtime(), SessionRequest(8192, history = listOf(
            ChatTurn(ChatTurn.Role.USER, "first photo", listOf(first.path)),
            ChatTurn(ChatTurn.Role.ASSISTANT, "first answer")
        )))
        session.send("second photo", listOf(second.path)).collect()
        assertEquals(listOf(1, 2), images.captured.map { it.single().toInt() })
        val json = JSONArray(messages.captured)
        assertTrue(json.getJSONObject(0).getString("content").contains("<media>"))
        assertFalse(json.getJSONObject(1).getString("content").contains("<media>"))
        assertTrue(json.getJSONObject(2).getString("content").contains("<media>"))
    }

    @Test fun largeToolResultIsNotSentToNativeEvenWhenFirstRoundFits() = runTest {
        val engine = mockk<GGMLEngine>(relaxed = true)
        every { engine.generateMultiTurnFlow(any(), any()) } returns flowOf(
            GenerationEvent.Token("""<tool_call>{"name":"lookup","arguments":{}}</tool_call>""")
        )
        var calls = 0
        val tool = object : ChatTool {
            override val spec = ToolSpec("lookup", "Look up a value", emptyList())
            override suspend fun run(arguments: Map<String, String>): String {
                calls++
                return "x".repeat(1600)
            }
        }
        val session = GgufChatSession(engine, runtime(), SessionRequest(512, tools = listOf(tool)))
        val failure = runCatching { session.send("find it").collect() }.exceptionOrNull()
        assertTrue(failure is ContextBudgetExceededException)
        assertEquals(1, calls)
        verify(exactly = 1) { engine.generateMultiTurnFlow(any(), any()) }
    }

    @Test fun foldedDigestAndFullSchemaConsumeInputSpace() = runTest {
        val engine = mockk<GGMLEngine>(relaxed = true)
        val tool = mockk<ChatTool>()
        every { tool.spec } returns ToolSpec("lookup", "a".repeat(700), emptyList())
        val session = GgufChatSession(engine, runtime(), SessionRequest(
            512, systemInstruction = "s".repeat(160), priorSummary = "d".repeat(400), tools = listOf(tool)))
        val failure = runCatching { session.send("find it").collect() }.exceptionOrNull()
        assertTrue(failure is ContextBudgetExceededException)
        verify(exactly = 0) { engine.resetKvCache() }
    }

    @Test fun missingNewPhotoNeverFallsBackToSendingPlainText() = runTest {
        val engine = mockk<GGMLEngine>(relaxed = true)
        every { engine.isVlmLoaded } returns true
        every { engine.getVlmDefaultMarker() } returns "<media>"
        val session = GgufChatSession(engine, runtime(), SessionRequest(8192))
        val before = session.estimatedTokensInContext
        val failure = runCatching { session.send("look", listOf(folder.root.resolve("missing").path)).collect() }.exceptionOrNull()
        assertTrue(failure is java.io.IOException)
        assertEquals(before, session.estimatedTokensInContext)
        verify(exactly = 0) { engine.resetKvCache() }
    }

    @Test fun deletedHistoricalPhotoDoesNotBlockAReopenedTextChat() = runTest {
        val engine = mockk<GGMLEngine>(relaxed = true)
        val messages = io.mockk.slot<String>()
        every { engine.generateMultiTurnFlow(capture(messages), any()) } returns emptyFlow()
        val session = GgufChatSession(engine, runtime(), SessionRequest(512, history = listOf(
            ChatTurn(ChatTurn.Role.USER, "please label it", listOf(folder.root.resolve("gone").path)),
            ChatTurn(ChatTurn.Role.ASSISTANT, "a tree")
        )))
        session.send("what was the label?").collect()
        val first = JSONArray(messages.captured).getJSONObject(0).getString("content")
        assertTrue(first.contains("please label it"))
        assertTrue(first.contains("unavailable"))
        verify(exactly = 0) { engine.getVlmDefaultMarker() }
    }
}
