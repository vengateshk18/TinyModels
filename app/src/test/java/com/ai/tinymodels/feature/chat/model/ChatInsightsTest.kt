package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.WebSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatInsightsTest {
    private val ready = ChatUiState(model = ModelChipState.Ready("m", "CPU"))

    @Test fun `search and reasoning are distinct from preparation and answering`() {
        val state = ready.copy(generation = GenerationState.GENERATING)
        assertEquals(HeaderPhase.READY, headerPhase(ready, false))
        assertEquals(HeaderPhase.SEARCHING, headerPhase(state, true))
        assertEquals("PREPARING", headerPhase(state, false).name)
        val placeholder = UiChatMessage("pending", false, "", isStreaming = true)
        assertEquals("PREPARING", headerPhase(state.copy(messages = listOf(placeholder)), false).name)
        val thinking = UiChatMessage("a", false, "", isStreaming = true, thinking = "idea")
        assertEquals(HeaderPhase.THINKING, headerPhase(state.copy(messages = listOf(thinking)), false))
        assertEquals(HeaderPhase.WRITING, headerPhase(state.copy(messages = listOf(thinking.copy(text = "text"))), false))
        assertEquals(HeaderPhase.LOADING, headerPhase(state.copy(modelLoadProgress = ModelLoadProgress("other")), true))
        assertEquals(HeaderPhase.COMPACTING, headerPhase(ready.copy(isCompacting = true), false))
    }

    @Test fun `native search and incremental reasoning use the real reply phase`() {
        val state = ready.copy(generation = GenerationState.GENERATING)
        for ((reply, header) in listOf(
            ReplyPhase.PREPARING to HeaderPhase.PREPARING,
            ReplyPhase.SEARCHING to HeaderPhase.SEARCHING,
            ReplyPhase.THINKING to HeaderPhase.THINKING,
            ReplyPhase.RESPONDING to HeaderPhase.WRITING
        )) {
            val timeline = ReplyTimeline(0, listOf(ReplyStep(reply, 0)))
            assertEquals(header, headerPhase(state.copy(replyTimeline = timeline), searching = false))
        }
        val opening = ReplyTimeline(0, listOf(ReplyStep(ReplyPhase.SEARCHING, 0, requestedUrl = "https://example.org")))
        assertEquals(HeaderPhase.BROWSING, headerPhase(state.copy(replyTimeline = opening), searching = false))
        assertEquals(HeaderPhase.TRANSCRIBING, headerPhase(ready, searching = false, transcribing = true))
    }

    @Test fun `queued reply status survives another request loading the model`() {
        val queued = ChatUiState(
            model = ModelChipState.Loading,
            generation = GenerationState.GENERATING,
            serverQueued = true,
        )
        assertEquals(HeaderPhase.QUEUED, headerPhase(queued, false))
        assertEquals(HeaderPhase.LOADING, headerPhase(queued.copy(serverQueued = false), false))
    }

    @Test fun `timing counts first visible answer once and uses the whole model call for rate`() {
        var now = 1_000_000_000L
        val timer = ReplyTimer("a") { now }
        timer.onChunk(" ")
        now += 120_000_000
        timer.onChunk("a")
        now += 880_000_000
        timer.onChunk("answer!")
        val stats = requireNotNull(timer.finish("answer!!", "word"))
        assertEquals(120L, stats.firstAnswerMs)
        assertEquals(1_000L, stats.generationMs)
        assertEquals(3, stats.estimatedTokens)
        assertEquals(3.0, stats.estimatedTokensPerSecond, 0.001)
    }

    @Test fun `no invented latency or speed for empty output or zero duration`() {
        var now = 0L
        val timer = ReplyTimer("a") { now }
        assertNull(timer.finish("hello", ""))
        now += 1_000_000
        assertNull(timer.finish("", ""))
        assertNull(timer.finish("", "thought")?.firstAnswerMs)
    }

    @Test fun `chat totals ignore empty and unfinished placeholders and count unique source URLs`() {
        val source = WebSearchResult("One", "https://example.org", "")
        val messages = listOf(
            UiChatMessage("p", true, "user", tokenCount = 1, imagePath = "photo"),
            UiChatMessage("a", false, "answer", tokenCount = 2, webSearchSources = listOf(source)),
            UiChatMessage("b", false, "partial", isStreaming = true),
            UiChatMessage("c", false, ""),
            UiChatMessage("d", false, "response", webSearchSources = listOf(source))
        )
        val totals = conversationTotals(messages)
        assertEquals(2, totals.replies)
        assertEquals(1, totals.prompts)
        assertEquals(1, totals.photos)
        assertEquals(1, totals.distinctSources)
        assertEquals(2, totals.sourcedReplies)
        assertEquals(1L, totals.inputTokens)
        assertEquals(4L, totals.outputTokens)
    }

    @Test fun `the focused reply must still exist and cannot be streaming`() {
        val stats = ReplyStats("a", 50, 120, 1)
        val a = UiChatMessage("a", false, "done")
        val state = ready.copy(lastReplyStats = stats, messages = listOf(a))
        assertEquals(stats, state.latestReplyStats())
        assertNull(state.copy(messages = listOf(a.copy(id = "b"))).latestReplyStats())
        assertNull(state.copy(messages = listOf(a.copy(isStreaming = true))).latestReplyStats())
    }

    @Test fun `usage stays finite with no window or an overfull conversation`() {
        assertEquals(0f, usageFraction(2, 0), 0f)
        assertEquals(0f, usageFraction(-1, 100), 0f)
        assertEquals(0.25f, usageFraction(1, 4), 0f)
        assertEquals(1f, usageFraction(6, 4), 0f)
    }
}
