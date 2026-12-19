package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.PageContent
import com.ai.tinymodels.domain.model.WebSearchResults
import com.ai.tinymodels.domain.repository.WebSearchException
import com.ai.tinymodels.domain.repository.WebSearchRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * One observer per room, shared by app searches and LiteRT's synchronous tools.
 * No global listener, inferred searches from citations, or extra network calls.
 */
internal class TimelineSearch(
    private val delegate: WebSearchRepository,
    private val state: MutableStateFlow<ChatUiState>,
    private val requestedByModel: Boolean = false
) : WebSearchRepository {
    override suspend fun search(
        query: String, maxResults: Int, pageBudgetChars: Int, pagesToRead: Int
    ): WebSearchResults {
        val step = ReplyStep(
            ReplyPhase.SEARCHING, System.nanoTime(), query = query.trim(),
            toolName = "web_search".takeIf { requestedByModel }
        )
        return trace(step, { delegate.search(query, maxResults, pageBudgetChars, pagesToRead) }) { search ->
            step.copy(
                query = search.query.ifBlank { step.query },
                results = search.results.map { it.copy(snippet = "", query = "") },
                openedUrls = search.pages.filter { it.text.isNotBlank() }.map { it.url }.distinct(),
                searchOutcome = when {
                    search.isNotEmpty -> SearchOutcome.FOUND
                    search.blocked -> SearchOutcome.BLOCKED
                    else -> SearchOutcome.EMPTY
                }
            )
        }
    }

    override suspend fun openPage(url: String, query: String?, maxChars: Int): PageContent? {
        val step = ReplyStep(
            ReplyPhase.SEARCHING, System.nanoTime(), requestedUrl = url,
            toolName = "open_page".takeIf { requestedByModel }
        )
        return trace(step, { delegate.openPage(url, query, maxChars) }) { page ->
            if (page == null || page.text.isBlank()) step.copy(searchOutcome = SearchOutcome.FAILED)
            else step.copy(searchOutcome = SearchOutcome.FOUND, openedUrls = listOf(page.url))
        }
    }

    private suspend fun <T> trace(step: ReplyStep, call: suspend () -> T, describe: (T) -> ReplyStep): T {
        // A global preference can be revoked during an in-flight turn. A tool
        // registered on the previous configuration must not initiate a lookup.
        val room = state.value
        if (!room.webSearchAvailable || !room.webSearchEnabled) {
            throw WebSearchException("Web search is disabled.")
        }
        state.update { current ->
            val timeline = current.replyTimeline ?: return@update current
            if (timeline.activePhase == null || timeline.activePhase == ReplyPhase.SEARCHING) current
            else current.copy(replyTimeline = timeline.advance(step))
        }
        val result = try {
            call()
        } catch (error: Exception) {
            // A cancelled turn closes its own interval. Provider timeouts inside
            // an otherwise live turn are failed searches, not a stuck spinner.
            currentCoroutineContext().ensureActive()
            complete(step, step.copy(searchOutcome = SearchOutcome.FAILED))
            throw error
        }
        complete(step, describe(result))
        return result
    }

    private fun complete(step: ReplyStep, details: ReplyStep) {
        val waiting = ReplyStep(
            ReplyPhase.PREPARING, System.nanoTime(),
            preparation = ReplyPreparation.RESUMING.takeIf { requestedByModel }
        )
        state.update { current ->
            val timeline = current.replyTimeline ?: return@update current
            // A late native callback must not mutate another attempt or another chat.
            if (timeline.steps.lastOrNull() !== step) current
            else current.copy(replyTimeline = timeline.advance(waiting, details))
        }
    }
}
