package com.ai.tinymodels.feature.models.downloaded

import com.ai.tinymodels.domain.model.SavedReply
import com.ai.tinymodels.feature.chat.model.ReplyActivityCodec
import com.ai.tinymodels.feature.chat.model.ReplyOutcome
import com.ai.tinymodels.feature.chat.model.ReplyPhase
import com.ai.tinymodels.feature.chat.model.ReplyStep
import com.ai.tinymodels.feature.chat.model.ReplyTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplySpeedTest {
    private fun activity(vararg steps: Pair<ReplyPhase, Long>): String {
        var at = 0L
        return checkNotNull(ReplyActivityCodec.encode(ReplyTimeline(0, steps.map { (phase, ms) ->
            ReplyStep(phase, at * 1_000_000, ms).also { at += ms }
        }, ReplyOutcome.COMPLETE)))
    }

    private fun reply(model: String, used: Long, tokens: Int, activity: String?) = SavedReply(model, used, tokens, activity)

    @Test fun onlyTimeSpentWritingCounts() {
        val use = textModelUse(listOf(reply("m", 7, 100, activity(
            ReplyPhase.PREPARING to 9_000, ReplyPhase.THINKING to 4_000, ReplyPhase.RESPONDING to 6_000
        ))))
        assertEquals(10f, use.getValue("m").speed!!, .01f)
        assertEquals(7L, use.getValue("m").lastUsedAt)
    }

    @Test fun allChatsOfAModelAreAveragedAndCounted() {
        val use = textModelUse(listOf(
            reply("m", 7, 100, activity(ReplyPhase.RESPONDING to 10_000)),
            reply("m", 9, 300, activity(ReplyPhase.RESPONDING to 10_000)),
            reply("m", 3, 0, null)
        )).getValue("m")
        assertEquals(20f, use.speed!!, .01f)
        assertEquals(3, use.count)
        assertEquals(9L, use.lastUsedAt)
    }

    @Test fun repliesThatUsedToolsAreLeftOutBecauseTheirTokensAreNotAllSaved() {
        val use = textModelUse(listOf(reply("m", 1, 50, activity(
            ReplyPhase.THINKING to 1_000, ReplyPhase.USING_TOOL to 500, ReplyPhase.RESPONDING to 1_000
        ))))
        assertNull(use.getValue("m").speed)
    }

    @Test fun aReplyTooShortToMeasureGivesNoSpeed() {
        assertNull(textModelUse(listOf(reply("m", 1, 4, activity(ReplyPhase.RESPONDING to 200)))).getValue("m").speed)
        assertTrue(textModelUse(emptyList()).isEmpty())
    }
}
