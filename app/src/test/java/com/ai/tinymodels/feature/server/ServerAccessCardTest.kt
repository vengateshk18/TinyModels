package com.ai.tinymodels.feature.server

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAccessCardTest {
    private val root = File("src/main/java/com/ai/tinymodels/feature/server")

    @Test fun accessChoicesExplainTheirReachAndWarnBeforeSharing() {
        val picker = root.resolve("AppServerScreen.kt").readText().substringAfter("private fun AccessPicker(").substringBefore("private class PrivateRelayInput")
        val row = root.resolve("ServerCards.kt").readText().substringAfter("fun AccessRow(")
        for (detail in listOf("server_phone_hint", "server_wifi_reach", "server_internet_reach")) assertTrue("Missing reach: $detail", "R.string.$detail" in row)
        for (detail in listOf("server_wifi_hint", "server_internet_hint", "server_model_scope")) assertTrue("Missing warning: $detail", "R.string.$detail" in picker)
    }

    @Test fun theTimeLimitCanBeChosenBeforeAndWhileRunning() {
        val screen = root.resolve("AppServerScreen.kt").readText()
        assertTrue("LimitRow(limit, onLimit)" in screen)
        assertTrue("LimitRow(running.clock?.minutes, onLimit)" in screen)
        assertFalse("no fixed length any more", "SESSION_DURATION" in root.resolve("AppServerService.kt").readText())
    }
}
