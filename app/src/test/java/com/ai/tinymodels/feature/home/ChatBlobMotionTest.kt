package com.ai.tinymodels.feature.home

import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBlobMotionTest {
    @Test
    fun `the blob outline wobbles but never strays far from a circle`() {
        val radii = (0 until 360).flatMap { degree ->
            listOf(0f, .3f, .7f).map { time -> ChatBlobMotion.radius(degree * PI.toFloat() / 180f, time) }
        }
        assertTrue(radii.all { it in .88f..1.12f })
        assertTrue(radii.maxOrNull()!! - radii.minOrNull()!! > .05f)
    }

    @Test
    fun `the blob is a closed loop`() {
        assertEquals(ChatBlobMotion.radius(0f, .4f), ChatBlobMotion.radius(2 * PI.toFloat(), .4f), .0001f)
    }

    @Test
    fun `typing dots hop one after another and rest on the baseline`() {
        assertEquals(0f, ChatBlobMotion.dotLift(phase = 0f, index = 0), .001f)
        assertTrue(ChatBlobMotion.dotLift(phase = .15f, index = 0) > 0f)
        assertEquals(0f, ChatBlobMotion.dotLift(phase = .15f, index = 2), .001f)
        assertTrue((0..100).all { ChatBlobMotion.dotLift(it / 100f, 1) in 0f..1f })
    }

    @Test
    fun `sparkles twinkle out of step with each other`() {
        assertTrue(ChatBlobMotion.twinkle(.1f, 0) != ChatBlobMotion.twinkle(.1f, 1))
        assertTrue((0..100).all { ChatBlobMotion.twinkle(it / 100f, 2) in 0f..1f })
    }
}
