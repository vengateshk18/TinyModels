package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeQuickActionsTest {

    @Test
    fun `dashboard row contains only new chat voice and web search`() {
        assertEquals(
            listOf(HomeQuickAction.NEW_CHAT, HomeQuickAction.VOICE_MODE, HomeQuickAction.WEB_SEARCH),
            HomeQuickActions.grid(hasModel = true, webSearchEnabled = false).map { it.action }
        )
    }

    @Test
    fun `grid locks model actions when no model is downloaded`() {
        val grid = HomeQuickActions.grid(hasModel = false, webSearchEnabled = true)

        assertFalse(grid.first { it.action == HomeQuickAction.NEW_CHAT }.enabled)
        assertFalse(grid.first { it.action == HomeQuickAction.VOICE_MODE }.enabled)
        assertFalse(grid.first { it.action == HomeQuickAction.WEB_SEARCH }.enabled)
    }

    @Test
    fun `grid enables web search when the setting is on`() {
        val grid = HomeQuickActions.grid(hasModel = true, webSearchEnabled = true)

        assertTrue(grid.all { it.enabled })
    }

    @Test
    fun `grid locks web search when the setting is off`() {
        val grid = HomeQuickActions.grid(hasModel = true, webSearchEnabled = false)

        assertFalse(grid.first { it.action == HomeQuickAction.WEB_SEARCH }.enabled)
        assertTrue(grid.first { it.action == HomeQuickAction.NEW_CHAT }.enabled)
    }
}
