package com.ai.tinymodels.feature.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetNavigationTest {
    @Test
    fun `each widget action resolves to its app destination`() {
        assertEquals(WidgetDestination.Models, destination("OPEN_MODELS"))
        assertEquals(WidgetDestination.NewChat, destination("NEW_CHAT"))
        assertEquals(WidgetDestination.Discover, destination("OPEN_DISCOVER"))
        assertEquals(WidgetDestination.DailyChess, destination("OPEN_CHESS"))
        assertEquals(WidgetDestination.DailyWord, destination("OPEN_WORD"))
        val id = "6352ff72-57fe-4727-9337-596a4ab262d7"
        assertEquals(WidgetDestination.OpenChat(id), destination("OPEN_CHAT", id))
    }

    @Test
    fun `saved chat actions reject malformed IDs and the new chat sentinel`() {
        listOf(null, "", "new", "   ", "../models", "chat?id=other").forEach { id ->
            assertNull(destination("OPEN_CHAT", id))
        }
    }

    @Test
    fun `launch and unrecognized actions do not navigate`() {
        assertNull(destination(null))
        assertNull(destination("UNKNOWN"))
    }

    private fun destination(action: String?, id: String? = null): WidgetDestination? =
        WidgetNavigation.target(action?.let { "com.ai.tinymodels.action.widget.$it" }, id)
}
