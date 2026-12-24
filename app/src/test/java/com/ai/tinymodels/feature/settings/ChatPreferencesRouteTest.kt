package com.ai.tinymodels.feature.settings

import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.WebSearchMode
import com.ai.tinymodels.domain.model.webSearchMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPreferencesRouteTest {
    private fun read(path: String) =
        File("src/main/java/com/ai/tinymodels", path).readText()

    @Test fun chatSectionKeepsTwoSwitchesAndLinksToItsDetails() {
        val settings = read("feature/settings/SettingsScreen.kt")
        val section = settings.substringAfter("private fun ChatInferenceSection(")
            .substringBefore("@Composable")
        assertEquals(2, Regex("SettingsSwitchItem\\(").findAll(section).count())
        // Thinking, web search, performance, reply language and voice.
        assertEquals(5, Regex("SettingsNavigationItem\\(").findAll(section).count())
        val nav = read("feature/navigation/TinyModelsApp.kt")
        for (route in listOf("CHAT_THINKING", "CHAT_SEARCH", "CHAT_PERFORMANCE")) {
            assertTrue(nav.contains("composable(Routes.$route)"))
        }
    }

    @Test fun existingPreferencesKeepTheSameEffectiveWebSearchMode() {
        assertEquals(WebSearchMode.OFF, AppSettings(webSearchEnabled = false, webSearchAlways = false).webSearchMode)
        assertEquals(WebSearchMode.OFF, AppSettings(webSearchEnabled = false, webSearchAlways = true).webSearchMode)
        assertEquals(WebSearchMode.WHEN_NEEDED, AppSettings(webSearchEnabled = true, webSearchAlways = false).webSearchMode)
        assertEquals(WebSearchMode.ALWAYS, AppSettings(webSearchEnabled = true, webSearchAlways = true).webSearchMode)
        for (mode in WebSearchMode.entries) {
            assertEquals(mode, AppSettings(webSearchEnabled = mode.enabled, webSearchAlways = mode.always).webSearchMode)
        }
    }

    @Test fun searchModeWritesBothLegacyFlagsInOneTransaction() {
        val impl = read("data/repository/SettingsRepositoryImpl.kt")
            .substringAfter("override suspend fun setWebSearchMode(")
            .substringBefore("override suspend fun")
        assertTrue(impl.contains("it[Keys.WEB_SEARCH_ENABLED]"))
        assertTrue(impl.contains("it[Keys.WEB_SEARCH_ALWAYS]"))
        assertEquals(1, Regex("dataStore.edit").findAll(impl).count())
    }
}
