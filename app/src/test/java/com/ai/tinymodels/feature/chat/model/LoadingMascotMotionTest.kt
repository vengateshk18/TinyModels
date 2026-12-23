package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.feature.chat.model.ModelLoadProgress.LoadStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadingMascotMotionTest {

    @Test
    fun moodFollowsTheEngineHonestly() {
        assertEquals(MascotMood.WAKING, mascotMood(0f, LoadStage.INITIALIZING))
        assertEquals(MascotMood.READING, mascotMood(0.1f, LoadStage.INITIALIZING))
        assertEquals(MascotMood.READING, mascotMood(0.29f, LoadStage.INITIALIZING))
        // The long blocking span has no measurement: the mascot thinks, it doesn't pretend to read faster.
        assertEquals(MascotMood.THINKING, mascotMood(0.3f, LoadStage.INITIALIZING))
        assertEquals(MascotMood.THINKING, mascotMood(0.5f, LoadStage.LOADING_WEIGHTS))
        assertEquals(MascotMood.HAPPY, mascotMood(1f, LoadStage.READY))
        assertEquals(MascotMood.HAPPY, mascotMood(0.4f, LoadStage.READY))
    }

    @Test
    fun eyesStayOpenAndBlinkBrieflyOncePerCycle() {
        assertEquals(1f, mascotEyeOpenness(0L, periodMs = 3000, blinkMs = 200), 0f)
        assertEquals(1f, mascotEyeOpenness(2700L, periodMs = 3000, blinkMs = 200), 0f)
        // Fully shut halfway through the blink, then open again.
        assertEquals(0f, mascotEyeOpenness(2900L, periodMs = 3000, blinkMs = 200), 0.001f)
        assertEquals(0.5f, mascotEyeOpenness(2850L, periodMs = 3000, blinkMs = 200), 0.001f)
        assertEquals(1f, mascotEyeOpenness(3000L, periodMs = 3000, blinkMs = 200), 0f)
        for (t in 0L..6000L step 37) {
            val open = mascotEyeOpenness(t, periodMs = 3000, blinkMs = 200)
            assertTrue("openness $open at $t", open in 0f..1f)
        }
    }

    @Test
    fun tipsRotateInOrderAndWrap() {
        assertEquals(0, loadingTipIndex(0L, count = 3, periodMs = 4000))
        assertEquals(0, loadingTipIndex(3999L, count = 3, periodMs = 4000))
        assertEquals(1, loadingTipIndex(4000L, count = 3, periodMs = 4000))
        assertEquals(2, loadingTipIndex(8000L, count = 3, periodMs = 4000))
        assertEquals(0, loadingTipIndex(12000L, count = 3, periodMs = 4000))
        assertEquals(0, loadingTipIndex(5000L, count = 0, periodMs = 4000))
        assertEquals(0, loadingTipIndex(-10L, count = 3, periodMs = 4000))
    }

    @Test
    fun weightParticlesAreEvenlyStaggeredAndStayInRange() {
        val phases = (0 until 4).map { weightParticlePhase(0L, it, count = 4, cycleMs = 1000) }
        assertEquals(listOf(0f, 0.25f, 0.5f, 0.75f), phases)
        assertEquals(0.5f, weightParticlePhase(500L, 0, count = 4, cycleMs = 1000), 0.0001f)
        for (t in 0L..5000L step 13) for (i in 0 until 6) {
            val phase = weightParticlePhase(t, i, count = 6, cycleMs = 1000)
            assertTrue("phase $phase", phase >= 0f && phase < 1f)
        }
    }
}
