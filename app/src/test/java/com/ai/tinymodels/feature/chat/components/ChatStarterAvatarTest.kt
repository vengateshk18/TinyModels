package com.ai.tinymodels.feature.chat.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatStarterAvatarTest {
    @Test fun signalOrbitsTheFloatingCoreAndLoopsWithoutJumping() {
        val start = chatStarterPose(0f)
        assertEquals(start, chatStarterPose(1f))
        assertEquals(98f, start.signalX)
        assertEquals(30f, chatStarterPose(.5f).signalX)
        assertEquals(29f, chatStarterPose(.25f).signalY)
        assertEquals(13f, chatStarterPose(.75f).signalY)
        assertTrue(chatStarterPose(.72f).eyeHeight < start.eyeHeight)
        assertEquals(6f, chatStarterPose(.5f).lift)
    }
}
