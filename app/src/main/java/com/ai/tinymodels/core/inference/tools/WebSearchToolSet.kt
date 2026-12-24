package com.ai.tinymodels.core.inference.tools

import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.domain.repository.WebSearchException
import com.ai.tinymodels.domain.repository.WebSearchRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The model-callable `web_search` and `open_page` tools, exposed through [chatTools]
 * when (and only when) web search is enabled for the chat. LiteRT-LM runs them
 * through automatic tool calling; GGUF runs them through the prompt tool format.
 *
 * Backed by the keyless HTML fallback chain (DDG Lite → DDG HTML → Bing),
 * so it answers live queries (news, prices, scores, weather, releases) —
 * not just encyclopedia entities. Returns compact plain text plus the top
 * page's excerpt, and degrades gracefully ("Search unavailable…",
 * "blocked…", "no results…") so the model answers from its own knowledge
 * instead of crashing the turn.
 */
@Singleton
class WebSearchToolSet @Inject constructor(
    private val webSearchRepository: WebSearchRepository
) {

    fun webSearch(query: String): String {
        val startedAt = System.currentTimeMillis()
        TinyLog.i(TAG, "Model called web_search: query=\"$query\"")
        if (query.isBlank()) {
            TinyLog.w(TAG, "web_search called with an empty query")
            return "Search query was empty."
        }
        return try {
            // The repository switches to IO internally; the tool itself may
            // be invoked on the runtime's executor thread.
            val search = kotlinx.coroutines.runBlocking {
                webSearchRepository.search(query.trim(), maxResults = 5)
            }
            val elapsedMs = System.currentTimeMillis() - startedAt
            val results = search.results
            if (results.isEmpty()) {
                if (search.blocked) {
                    TinyLog.w(TAG, "web_search blocked for \"$query\" in ${elapsedMs}ms")
                    "Web search was blocked by the search engines for \"$query\". Answer from your own knowledge and say the live search was blocked."
                } else {
                    TinyLog.w(TAG, "web_search returned 0 results for \"$query\" in ${elapsedMs}ms")
                    "No results found for \"$query\". Answer from your own knowledge and say you could not verify with a web search."
                }
            } else {
                TinyLog.i(
                    TAG,
                    "web_search returned ${results.size} results for \"$query\" in ${elapsedMs}ms: " +
                        results.joinToString(" | ") { it.url }
                )
                val toolText = buildString {
                    appendLine("Web search results for \"${search.query}\":")
                    results.forEachIndexed { index, result ->
                        appendLine(result.toToolText(index + 1))
                    }
                    if (search.leadText.isNotEmpty()) {
                        appendLine()
                        appendLine("Excerpt from ${results.first().displayHost}:")
                        appendLine(search.leadText.take(800))
                    }
                }
                // The exact tool payload the runtime feeds back into the
                // generation loop — logged so the journey filter shows what
                // the model actually receives from the tool.
                TinyLog.i(TAG, "JOURNEY: web_search tool result fed back to model (${toolText.length} chars):\n$toolText")
                toolText
            }
        } catch (e: WebSearchException) {
            TinyLog.e(TAG, "web_search failed for \"$query\": ${e.message}", e)
            "Search unavailable (${e.message}). Answer from your own knowledge and say you could not verify with a web search."
        } catch (e: Exception) {
            TinyLog.e(TAG, "web_search failed unexpectedly for \"$query\"", e)
            "Search unavailable. Answer from your own knowledge and say you could not verify with a web search."
        }
    }

    fun openPage(url: String): String {
        val startedAt = System.currentTimeMillis()
        val safeUrl = url.trim()
        TinyLog.i(TAG, "Model called open_page: url=\"$safeUrl\"")
        if (safeUrl.isBlank()) return "Page URL was empty."
        return try {
            val page = kotlinx.coroutines.runBlocking {
                webSearchRepository.openPage(safeUrl, maxChars = 2_500)
            }
            val elapsedMs = System.currentTimeMillis() - startedAt
            if (page == null) {
                TinyLog.w(TAG, "open_page unreadable for \"$safeUrl\" in ${elapsedMs}ms")
                "Could not read that page. Answer from your own knowledge and say the page could not be read."
            } else {
                TinyLog.i(TAG, "open_page read ${page.text.length} chars from \"$safeUrl\" in ${elapsedMs}ms")
                buildString {
                    appendLine("Readable text from $safeUrl:")
                    appendLine()
                    appendLine(com.ai.tinymodels.core.network.WebSearchPrompt.fenceUntrusted("WEB_PAGE", page.text))
                }
            }
        } catch (e: Exception) {
            TinyLog.e(TAG, "open_page failed for \"$safeUrl\"", e)
            "Could not read that page. Answer from your own knowledge and say the page could not be read."
        }
    }

    /** The same two tools as [ChatTool]s, for both LiteRT-LM and the GGUF prompt format. */
    fun chatTools(): List<ChatTool> = listOf(
        tool(SEARCH_SPEC) { arguments -> webSearch(arguments["query"].orEmpty()) },
        tool(OPEN_PAGE_SPEC) { arguments -> openPage(arguments["url"].orEmpty()) },
    )

    /** The lookups block on the network; keep them off the caller's thread. */
    private fun tool(spec: ToolSpec, block: (Map<String, String>) -> String): ChatTool = object : ChatTool {
        override val spec = spec
        override suspend fun run(arguments: Map<String, String>): String =
            withContext(Dispatchers.IO) { block(arguments) }
    }

    private companion object {
        private val SEARCH_SPEC = ToolSpec(
            name = "web_search",
            description = "Search the web for current or factual information the assistant does not know — " +
                "news, prices, scores, weather, releases, people, places, concepts. " +
                "Returns a numbered list of results with title, snippet and URL, plus an excerpt from the top page.",
            parameters = listOf(ToolParameter("query", "A short search query"))
        )
        private val OPEN_PAGE_SPEC = ToolSpec(
            name = "open_page",
            description = "Open a specific web page by URL and return its readable text. " +
                "Use this after web_search when a result needs detail, or when the user gives a URL.",
            parameters = listOf(ToolParameter("url", "The full page URL"))
        )

        // Same tag as ChatViewModel's JOURNEY logs so one logcat filter
        // (adb logcat -s TinyModelsJourney) shows the entire turn.
        private const val TAG = "TinyModelsJourney"
    }
}
