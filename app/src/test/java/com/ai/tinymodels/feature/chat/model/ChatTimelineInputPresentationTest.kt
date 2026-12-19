package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.feature.chat.components.isModelRequestedWebStep
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTimelineInputPresentationTest {
    @Test fun onlyTaggedWebStepsAreAttributedToTheModel() {
        fun step(phase: ReplyPhase, tool: String?) = ReplyStep(phase, startedAtNanos = 0L, toolName = tool)
        assertTrue(step(ReplyPhase.SEARCHING, "web_search").isModelRequestedWebStep())
        assertTrue(step(ReplyPhase.SEARCHING, "open_page").isModelRequestedWebStep())
        assertFalse(step(ReplyPhase.SEARCHING, null).isModelRequestedWebStep())
        assertFalse(step(ReplyPhase.SEARCHING, "unknown").isModelRequestedWebStep())
        assertFalse(step(ReplyPhase.USING_TOOL, "web_search").isModelRequestedWebStep())
    }
}
