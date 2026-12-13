package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatActivityPresentationTest {
    @Test fun `domain chips never render raw paths or non-web URLs`() {
        val urls = listOf(
            "https://www.example.org/a?token=private",
            "https://EXAMPLE.org/b",
            "file:///private/path",
            "https://username:secret@private.org/",
            "not a web URL"
        )
        assertEquals(listOf("example.org"), timelineDomains(urls))
    }

    @Test fun `a completed step keeps its measured time even after the sheet is reopened`() {
        assertEquals(123L, activityElapsedMs(0L, 123L, 5_000_000_000L))
        assertEquals(270L, activityElapsedMs(300_000_000L, null, 570_000_000L))
        assertEquals(0L, activityElapsedMs(600_000_000L, null, 570_000_000L))
    }

    @Test fun `only observed thinking intervals count and total freezes on interruption`() {
        val running = ReplyTimeline.start(0L)
            .advance(ReplyStep(ReplyPhase.THINKING, 250_000_000L))
            .advance(ReplyStep(ReplyPhase.SEARCHING, 450_000_000L))
            .advance(ReplyStep(ReplyPhase.THINKING, 950_000_000L))
        val live = running.timing(1_500_000_000L)
        assertEquals(1_500L, live.totalMs)
        assertEquals(750L, live.thinkingMs)
        val stopped = running.finish(ReplyOutcome.CANCELLED, 1_500_000_000L)
        assertEquals(live, stopped.timing(20_000_000_000L))
        assertNull(ReplyTimeline.start(0L).timing(100_000_000L).thinkingMs)
    }
}
