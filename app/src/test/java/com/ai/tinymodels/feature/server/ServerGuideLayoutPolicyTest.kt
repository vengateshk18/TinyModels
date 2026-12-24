package com.ai.tinymodels.feature.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerGuideLayoutPolicyTest {
    @Test fun eachTabGetsAnAdaptiveLandscapePanelWithoutCrushingLargeText() {
        assertTrue(serverGuideUsesTwoColumns(840, 1f))
        assertTrue(serverGuideUsesTwoColumns(680, 1.5f))
        assertFalse(serverGuideUsesTwoColumns(679, 1f))
        assertFalse(serverGuideUsesTwoColumns(840, 2f))
    }
    @Test fun streamingIsAvailableOnlyForChatAndDoesNotReplaceCatalogCommands() {
        assertEquals("list", GuideEndpoint.MODELS.command(stream = true))
        assertEquals("model", GuideEndpoint.MODEL.command(stream = true))
        assertEquals("chat", GuideEndpoint.CHAT.command(stream = false))
        assertEquals("stream", GuideEndpoint.CHAT.command(stream = true))
    }
}
