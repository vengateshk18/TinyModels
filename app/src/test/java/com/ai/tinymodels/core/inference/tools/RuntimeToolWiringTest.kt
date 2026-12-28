package com.ai.tinymodels.core.inference.tools

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Both runtimes take the same [ChatTool]s; only the calling format differs. */
class RuntimeToolWiringTest {
    private val runtime = File("src/main/java/com/ai/tinymodels/core/inference/runtime")

    @Test fun ggufCallsToolsThroughThePromptFormatInBoundedRounds() {
        val session = File(runtime, "LlamaChatSession.kt").readText()
        assertTrue(session.contains("PromptToolRunner(request.tools, MAX_TOOL_CALLS, MAX_TOOL_RESULT_CHARS)"))
        assertTrue(session.contains("PromptToolProtocol.instructions("))
    }

    @Test fun liteRtCallsTheSameToolsNatively() {
        val litert = File(runtime, "LitertLmRuntime.kt").readText()
        assertTrue(litert.contains("tool(OpenApiChatTool("))
        val request = File(runtime, "ModelRuntime.kt").readText()
        assertTrue(request.contains("val tools: List<ChatTool>"))
        assertFalse(request.contains("ToolProvider"))
    }
}
