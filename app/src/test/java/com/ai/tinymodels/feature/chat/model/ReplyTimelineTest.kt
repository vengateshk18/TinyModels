package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.core.inference.tools.WebSearchToolSet
import com.ai.tinymodels.domain.model.PageContent
import com.ai.tinymodels.domain.model.WebSearchResult
import com.ai.tinymodels.domain.model.WebSearchResults
import com.ai.tinymodels.domain.repository.WebSearchRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyTimelineTest {
    private val delegate = mockk<WebSearchRepository>()
    private val state = MutableStateFlow(ChatUiState(webSearchEnabled = true, replyTimeline = ReplyTimeline.start()))
    private val search = TimelineSearch(delegate, state)
    private val timeline get() = state.value.replyTimeline!!

    @Test fun realToolHandlersKeepSearchResultsSeparateFromPageReadsAndNeverStorePageText() {
        val url = "https://example.org/forecast"
        val result = WebSearchResult("Forecast", url, "private snippet")
        coEvery { delegate.search("weather", 5, 1500, 2) } returns WebSearchResults("weather", listOf(result))
        coEvery { delegate.openPage(url, null, 2500) } returns PageContent(url, "private text")
        coEvery { delegate.openPage("bad", null, 2500) } returns null
        val tools = WebSearchToolSet(search)
        assertTrue(tools.webSearch("  weather  ").contains(result.snippet))
        assertTrue(tools.openPage(url).contains("private text"))
        tools.openPage("bad")

        val steps = timeline.steps.filter { it.phase == ReplyPhase.SEARCHING }
        assertEquals(listOf("weather", null, null), steps.map { it.query })
        assertEquals(listOf(null, url, "bad"), steps.map { it.requestedUrl })
        assertEquals(listOf(url), steps[0].results.map { it.url })
        assertEquals(listOf(emptyList(), listOf(url), emptyList()), steps.map { it.openedUrls })
        assertEquals(listOf(SearchOutcome.FOUND, SearchOutcome.FOUND, SearchOutcome.FAILED),
            steps.map { it.searchOutcome })
        assertFalse(timeline.toString().contains("private"))
        assertEquals(ReplyPhase.PREPARING, timeline.activePhase)
    }

    @Test fun revokingWebAccessBlocksExistingNativeToolsBeforeTheyUseTheNetwork() {
        coEvery { delegate.search(any(), any(), any(), any()) } returns WebSearchResults("q", emptyList())
        coEvery { delegate.openPage(any(), any(), any()) } returns PageContent("https://example.org", "private text")
        val tools = WebSearchToolSet(search)
        state.value = state.value.copy(webSearchEnabled = true, webSearchAvailable = false)
        tools.webSearch("q")
        tools.openPage("https://example.org")
        io.mockk.coVerify(exactly = 0) { delegate.search(any(), any(), any(), any()) }
        io.mockk.coVerify(exactly = 0) { delegate.openPage(any(), any(), any()) }
        assertTrue(timeline.steps.none { it.phase == ReplyPhase.SEARCHING })
    }

    @Test fun failedOrTimedOutToolsDoNotLeaveTheModelStuckSearching() {
        val tools = WebSearchToolSet(search)
        coEvery { delegate.search(any(), any(), any(), any()) } throws CancellationException("provider deadline")
        tools.webSearch("weather")
        assertEquals(ReplyPhase.PREPARING, timeline.activePhase)
        assertEquals(SearchOutcome.FAILED, timeline.steps.single { it.query == "weather" }.searchOutcome)
    }

    @Test fun emptyAndBlockedAreDifferentFromFailed() = runBlocking {
        coEvery { delegate.search(any(), any(), any(), any()) } coAnswers {
            WebSearchResults(firstArg(), emptyList(), blocked = firstArg<String>() == "blocked")
        }
        search.search("empty")
        search.search("blocked")
        assertEquals(listOf(SearchOutcome.EMPTY, SearchOutcome.BLOCKED), timeline.steps.mapNotNull { it.searchOutcome })
    }

    @Test fun lateResultCannotModifyANewerTurn() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        coEvery { delegate.search(any(), any(), any(), any()) } coAnswers {
            entered.complete(Unit)
            release.await()
            WebSearchResults(firstArg(), emptyList())
        }
        val pending = async { search.search("old") }
        entered.await()
        assertEquals(ReplyPhase.SEARCHING, timeline.activePhase)
        val fresh = ReplyTimeline.start()
        state.value = ChatUiState(replyTimeline = fresh)
        release.complete(Unit)
        pending.await()
        assertSame(fresh, timeline)
    }

    @Test fun cumulativeSnapshotsDoNotFabricateThinkingAndInterleavingPreservesOrder() {
        val both = ChatStreamChunk(answer = "yes", thinking = "already present")
        val initial = timeline.onChunk(ChatStreamChunk.EMPTY, both)
        assertEquals(listOf(ReplyPhase.PREPARING, ReplyPhase.RESPONDING), initial.steps.map { it.phase })
        assertSame(initial, initial.onChunk(both, both))
        val thoughts = both.copy(thinking = "already present, additional reasoning")
        val more = initial.onChunk(both, thoughts)
        assertEquals(ReplyPhase.THINKING, more.activePhase)
        assertEquals(ReplyPhase.RESPONDING, more.onChunk(thoughts, thoughts.copy(answer = "yes!")).activePhase)
    }

    @Test fun intervalsAreMeasuredWithTheSameMonotonicClockAndFreezeAtStop() {
        val stopped = ReplyTimeline.start(900_000_000L)
            .advance(ReplyStep(ReplyPhase.RESPONDING, 1_225_000_000L))
            .finish(ReplyOutcome.CANCELLED, 1_900_000_000L)
        assertEquals(listOf(325L, 675L), stopped.steps.map { it.durationMs })
        assertEquals(null, stopped.activePhase)
        assertSame(stopped, stopped.finish(ReplyOutcome.COMPLETE, 5_000_000_000L))
    }
}
