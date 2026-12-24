package com.ai.tinymodels.core.inference.tools

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenApiChatToolTest {
    private val echo = object : ChatTool {
        override val spec = ToolSpec("calculator", "Exact math.", listOf(ToolParameter("expression", "Math")))
        override suspend fun run(arguments: Map<String, String>) = "got ${arguments["expression"]}"
    }

    @Test fun liteRtSeesTheSameDeclarationAsThePromptFormat() {
        val adapter = OpenApiChatTool(echo)
        assertEquals(echo.spec.toJson().toString(), JSONObject(adapter.getToolDescriptionJsonString()).toString())
    }

    @Test fun liteRtArgumentsReachTheToolAsText() {
        assertEquals("got 3 * 4", OpenApiChatTool(echo).execute("{\"expression\": \"3 * 4\"}"))
        assertEquals("got 12", OpenApiChatTool(echo).execute("{\"expression\": 12}"))
    }

    @Test fun brokenArgumentsAndLongResultsAreHandled() {
        assertEquals("got null", OpenApiChatTool(echo).execute("not json"))
        val long = object : ChatTool {
            override val spec = ToolSpec("device_snapshot", "Status.", emptyList())
            override suspend fun run(arguments: Map<String, String>) = "y".repeat(5_000)
        }
        val result = OpenApiChatTool(long, maxResultChars = 50).execute("{}")
        assertTrue(result.startsWith("y".repeat(50)) && result.length < 60)
    }
}
