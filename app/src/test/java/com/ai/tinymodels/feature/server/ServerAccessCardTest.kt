package com.ai.tinymodels.feature.server

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAccessCardTest {
    @Test fun accessChoicesDisplayIconsAndSeparateReachSecurityAndSessionDetails() {
        val source = File("src/main/java/com/ai/tinymodels/feature/server/AppServerScreen.kt").readText()
        val picker = source.substringAfter("private fun AccessPicker(").substringBefore("private class PrivateRelayInput")
        assertTrue("Every access choice needs a leading icon", "leadingIcon" in picker)
        for (detail in listOf("server_wifi_reach", "server_internet_reach", "server_model_scope", "server_shared_queue", "server_duration")) {
            assertTrue("Missing access point: $detail", "R.string.$detail" in picker)
        }
    }
}
