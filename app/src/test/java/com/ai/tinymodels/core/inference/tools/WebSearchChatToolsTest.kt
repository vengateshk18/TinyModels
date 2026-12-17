package com.ai.tinymodels.core.inference.tools

import com.ai.tinymodels.domain.model.PageContent
import com.ai.tinymodels.domain.model.WebSearchResult
import com.ai.tinymodels.domain.model.WebSearchResults
import com.ai.tinymodels.domain.repository.WebSearchRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchChatToolsTest {
    private val repository = mockk<WebSearchRepository>()

    @Test fun webSearchKeepsItsNamesSoBothRuntimesCallTheSameTools() {
        val tools = WebSearchToolSet(repository).chatTools()
        assertEquals(listOf("web_search", "open_page"), tools.map { it.spec.name })
        assertEquals(listOf("query"), tools[0].spec.parameters.map { it.name })
        assertEquals(listOf("url"), tools[1].spec.parameters.map { it.name })
    }

    @Test fun chatToolsRunTheExistingSearchAndPageReader() = runBlocking {
        val url = "https://example.org/a"
        coEvery { repository.search("weather", 5, any(), any()) } returns WebSearchResults(
            "weather",
            listOf(WebSearchResult("Forecast", url, "Sunny all week"))
        )
        coEvery { repository.openPage(url, null, 2_500) } returns PageContent(url, "Page body")
        val (search, open) = WebSearchToolSet(repository).chatTools()

        assertTrue(search.run(mapOf("query" to "weather")).contains("Sunny all week"))
        assertTrue(open.run(mapOf("url" to url)).contains("Page body"))
        assertEquals("Search query was empty.", search.run(emptyMap()))
    }
}
