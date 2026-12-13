package com.ai.tinymodels.feature.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerScreenPolicyTest {
    private val tiny = ServerModel("tiny", "Tiny", "/private/tiny.gguf")
    private val medium = ServerModel("medium", "Medium", "/private/medium.gguf")

    @Test fun defaultsToFirstAvailableModelButNeverSilentlySwitchesAChosenFile() {
        assertEquals(tiny, selectedServerModel(listOf(tiny, medium), null))
        assertEquals(medium, selectedServerModel(listOf(tiny, medium), medium.path))
        assertNull(selectedServerModel(listOf(tiny), medium.path))
        assertNull(selectedServerModel(emptyList(), null))
    }

    @Test fun onlyASingleSanitizedSegmentIsExposedToClients() {
        assertEquals("gemma.Q4", serverModelId("repo/quant/gemma.Q4.gguf"))
        assertEquals("My-Tiny-AI", serverModelId("My Tiny & AI.litertlm"))
        assertEquals("model", serverModelId("東京.gguf"))
        val longId = serverModelId("a".repeat(200) + ".gguf")
        assertTrue(longId.length in 1..64)
    }

    @Test fun cancelledPermissionCannotStartWifiSharingOnAndroid17() {
        assertFalse(allowedToShare(ServerAccess.WIFI, 37, localNetworkGranted = false))
        assertTrue(allowedToShare(ServerAccess.WIFI, 37, localNetworkGranted = true))
        assertTrue(allowedToShare(ServerAccess.WIFI, 36, localNetworkGranted = false))
        assertTrue(allowedToShare(ServerAccess.PHONE, 37, localNetworkGranted = false))
        assertTrue(allowedToShare(ServerAccess.INTERNET, 37, localNetworkGranted = false))
    }

    @Test fun countdownRoundsUpWithoutGoingNegative() {
        assertEquals("30:00", serverCountdown(1_800_000))
        assertEquals("01:01", serverCountdown(60_010))
        assertEquals("00:01", serverCountdown(1))
        assertEquals("00:00", serverCountdown(-1))
    }
}
