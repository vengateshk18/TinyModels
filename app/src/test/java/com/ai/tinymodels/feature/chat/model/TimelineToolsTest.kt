package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.ToolSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TimelineToolsTest {
    private val state = MutableStateFlow(ChatUiState(replyTimeline = ReplyTimeline.start()))
    private val timeline get() = state.value.replyTimeline!!

    private fun tool(name: String, body: () -> String) = object : ChatTool {
        override val spec = ToolSpec(name, name, emptyList())
        override suspend fun run(arguments: Map<String, String>): String = body()
    }

    @Test fun aToolCallShowsAsItsOwnStep() = runBlocking {
        val tools = TimelineTools(state)
        var seen: ReplyPhase? = null
        val wrapped = tools.wrap(tool("calculator") { seen = timeline.activePhase; "2 + 2 = 4" })

        assertEquals("2 + 2 = 4", wrapped.run(emptyMap()))
        assertEquals(ReplyPhase.USING_TOOL, seen)
        val step = timeline.steps.single { it.phase == ReplyPhase.USING_TOOL }
        assertEquals("calculator", step.toolName)
        assertTrue(step.durationMs != null)
        assertEquals(ReplyPhase.PREPARING, timeline.activePhase)
    }

    @Test fun aFailingToolStillClosesItsStep() = runBlocking {
        val wrapped = TimelineTools(state).wrap(tool("device_snapshot") { error("boom") })
        try {
            wrapped.run(emptyMap())
            fail("expected the tool error")
        } catch (expected: IllegalStateException) {
        }
        assertEquals(ReplyPhase.PREPARING, timeline.activePhase)
    }

    @Test fun webToolsAreLeftToTheSearchTimeline() {
        val web = tool("web_search") { "" }
        assertTrue(TimelineTools(state).wrap(web) === web)
    }

    @Test fun toolStepsSurviveTheSavedActivity() {
        val running = ReplyTimeline.start(0L)
            .advance(ReplyStep(ReplyPhase.USING_TOOL, 5_000_000L, toolName = "calculator"))
            .advance(ReplyStep(ReplyPhase.RESPONDING, 9_000_000L))
            .finish(ReplyOutcome.COMPLETE, 12_000_000L)
        val restored = ReplyActivityCodec.decode(ReplyActivityCodec.encode(running))!!
        assertEquals("calculator", restored.steps[1].toolName)
        assertEquals(ReplyPhase.USING_TOOL, restored.steps[1].phase)
    }
}
