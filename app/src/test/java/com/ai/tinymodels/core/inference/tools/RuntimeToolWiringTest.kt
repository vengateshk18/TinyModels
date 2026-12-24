package com.ai.tinymodels.core.inference.tools

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Both runtimes take the same [ChatTool]s; only the calling format differs. */
class RuntimeToolWiringTest {
    private val runtime = File("src/main/java/com/ai/tinymodels/core/inference/runtime")

    @Test fun ggufCallsToolsThroughThePromptFormat() {
        val gguf = File(runtime, "GgufRuntime.kt").readText()
        assertTrue(gguf.contains("override val supportsToolCalling: Boolean = true"))
        val session = File(runtime, "GgufChatSession.kt").readText()
        assertTrue(session.contains("PromptToolRunner("))
        assertTrue(session.contains("PromptToolProtocol.instructions("))
    }

    @Test fun ggufUsesBoundedToolRoundsAndRetainsNativeOwnershipThroughDrain() {
        val session = File(runtime, "GgufChatSession.kt").readText()
        val engine = File(runtime, "GgufRuntime.kt").readText()
        assertTrue(session.contains("maxToolCalls = 2"))
        assertTrue(session.contains("maxResultChars = 1_000"))
        assertTrue(session.contains("runtime.collectGenerationRound("))
        assertTrue(engine.contains("generationDrain.isSafeToReuse"))
    }

    @Test fun liteRtCallsTheSameToolsNatively() {
        val litert = File(runtime, "LitertLmRuntime.kt").readText()
        assertTrue(litert.contains("tool(OpenApiChatTool("))
        val request = File(runtime, "ModelRuntime.kt").readText()
        assertTrue(request.contains("val tools: List<ChatTool>"))
        assertFalse(request.contains("ToolProvider"))
    }
}
