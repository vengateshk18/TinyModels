package com.ai.tinymodels.feature.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val row = listOf("Appearance", "Themes & icons", null, "Dark")

    @Test fun `an empty search shows everything`() = assertTrue(settingMatches("  ", row))
    @Test fun `any part of any text matches in any case`() = assertTrue(settingMatches("dArK", row) && settingMatches("icon", row))
    @Test fun `every word must be found and order does not matter`() {
        assertTrue(settingMatches("icons appear", row))
        assertFalse(settingMatches("icons server", row))
    }
    @Test fun `hyphens do not matter`() {
        for (it in listOf("wifi", "wi-fi", "Wi fi")) assertTrue(it, settingMatches(it, listOf("Wi-Fi only downloads")) && settingMatches(it, listOf("Wi‑Fi")))
    }
    @Test fun `accents do not matter`() = assertTrue(settingMatches("espanol", listOf("Español")) && settingMatches("élan", listOf("Elan")))
    @Test fun `Tamil Hindi and Japanese signs do matter`() {
        assertTrue(settingMatches("மொழி", listOf("மொழி")))
        assertFalse(settingMatches("कि", listOf("का")))
        assertFalse(settingMatches("が", listOf("か")))
    }

    @Test fun `Settings has a search and every row takes part in it`() {
        val screen = File("src/main/java/com/ai/tinymodels/feature/settings/SettingsScreen.kt").readText()
        assertTrue(screen.contains("FeedTopBar(") && screen.contains("LocalSettingsSearch provides"))
        for (part in listOf("fun SettingsNavigationItem", "fun SettingsSwitchItem", "fun SettingsSection")) {
            assertTrue(part, screen.substringAfter(part).substringBefore("\n}\n").contains("Search"))
        }
    }
}
