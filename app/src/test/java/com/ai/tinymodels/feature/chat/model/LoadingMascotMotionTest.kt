package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.feature.chat.model.ModelLoadProgress.LoadStage
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadingMascotMotionTest {

    @Test
    fun moodFollowsTheEngineHonestly() {
        assertEquals(TinyMood.SLEEPY, mascotMood(0f, LoadStage.INITIALIZING))
        assertEquals(TinyMood.READING, mascotMood(0.1f, LoadStage.INITIALIZING))
        assertEquals(TinyMood.READING, mascotMood(0.29f, LoadStage.INITIALIZING))
        // The long blocking span has no measurement: the mascot thinks, it doesn't pretend to read faster.
        assertEquals(TinyMood.THINKING, mascotMood(0.3f, LoadStage.INITIALIZING))
        assertEquals(TinyMood.THINKING, mascotMood(0.5f, LoadStage.LOADING_WEIGHTS))
        assertEquals(TinyMood.CHEER, mascotMood(1f, LoadStage.READY))
        assertEquals(TinyMood.CHEER, mascotMood(0.4f, LoadStage.READY))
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
}
