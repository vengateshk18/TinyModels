package com.ai.tinymodels.feature.server

import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.feature.server.api.ChatSink
import com.ai.tinymodels.feature.server.api.ClientParameter
import com.ai.tinymodels.feature.server.api.ClientTool
import com.ai.tinymodels.feature.server.api.CompletionFinish
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerChatTest {
    private val events = mutableListOf<String>()
    private val sink = object : ChatSink() {
        override suspend fun invoke(text: String) { events += "text:$text" }
        override suspend fun thinking(text: String) { events += "think:$text" }
        override suspend fun tool(name: String, arguments: JSONObject) { events += "tool:$name:$arguments" }
    }
    private val weather = ClientTool("weather", "Weather", listOf(
        ClientParameter("city", "", "string", true), ClientParameter("days", "", "integer", false),
        ClientParameter("wind", "", "boolean", false), ClientParameter("tags", "", "array", false)
    ))

    @Test fun `arguments get the types the client asked for`() {
        val made = clientArguments(weather, mapOf("city" to "42", "days" to "3", "wind" to "true", "tags" to "[1,2]"))
        assertEquals("42", made.get("city"))
        assertEquals(3L, (made.get("days") as Number).toLong())
        assertEquals(true, made.get("wind"))
        assertEquals("[1,2]", made.getJSONArray("tags").toString())
    }

    @Test fun `a value that does not fit its type stays text`() =
        assertEquals("soon", clientArguments(weather, mapOf("days" to "soon")).get("days"))

    @Test fun `text and thinking arrive in pieces`() = runTest {
        val finish = answerClient(emptyList(), thinking = true, sink) {
            flow { emit(ChatStreamChunk("", "Hm")); emit(ChatStreamChunk("Hi", "Hmm")); emit(ChatStreamChunk("Hi you", "Hmm")) }
        }
        assertEquals(CompletionFinish.STOP, finish)
        assertEquals(listOf("think:Hm", "text:Hi", "think:m", "text: you").sorted(), events.sorted())
    }

    @Test fun `thinking is only sent to clients who asked`() = runTest {
        answerClient(emptyList(), thinking = false, sink) { flow { emit(ChatStreamChunk("Hi", "Hm")) } }
        assertEquals(listOf("text:Hi"), events)
    }

    @Test fun `a tool call goes to the client and ends the reply`() = runTest {
        val finish = answerClient(listOf(weather), thinking = false, sink) { tools ->
            flow { tools.single().run(mapOf("city" to "Chennai")); emit(ChatStreamChunk("It is sunny", "")) }
        }
        assertEquals(CompletionFinish.TOOL_CALLS, finish)
        assertEquals(listOf("tool:weather:{\"city\":\"Chennai\"}"), events)
    }
}
