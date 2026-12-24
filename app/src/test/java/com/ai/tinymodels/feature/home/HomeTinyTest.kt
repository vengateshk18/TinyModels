package com.ai.tinymodels.feature.home

import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTinyTest {
    @Test
    fun `Tiny reacts to what the phone can do and never makes a small phone feel bad`() {
        assertEquals(TinyMood.CURIOUS, AiCapability.LOW.tinyMood)
        assertEquals(TinyMood.IDLE, AiCapability.LIMITED.tinyMood)
        assertEquals(TinyMood.HAPPY, AiCapability.GOOD.tinyMood)
        assertEquals(TinyMood.CHEER, AiCapability.EXCELLENT.tinyMood)
        assertEquals(TinyMood.IDLE, AiCapability.UNKNOWN.tinyMood)
    }

    @Test
    fun `beside a model Tiny waves, paints or watches the download`() {
        assertEquals(TinyMood.HAPPY, pickMood(image = false, DownloadStatus.IDLE))
        assertEquals(TinyMood.PAINTING, pickMood(image = true, DownloadStatus.IDLE))
        assertEquals(TinyMood.CURIOUS, pickMood(image = false, DownloadStatus.DOWNLOADING))
        assertEquals(TinyMood.SLEEPY, pickMood(image = true, DownloadStatus.PAUSED))
        assertEquals(TinyMood.CONFUSED, pickMood(image = false, DownloadStatus.FAILED))
        assertEquals(TinyMood.CHEER, pickMood(image = true, DownloadStatus.COMPLETED))
    }

    @Test
    fun `only the first two wholly visible Tinys move`() {
        val places = mapOf("hero" to 100f..200f, "puzzle" to 400f..460f, "image" to 700f..800f, "week" to 1500f..1550f)
        assertEquals(setOf("hero", "puzzle"), tinysOnStage(places, 80f..1000f))
        // Half hidden behind the top bar no longer counts.
        assertEquals(setOf("puzzle", "image"), tinysOnStage(places, 150f..1000f))
        assertTrue(tinysOnStage(places, 2000f..3000f).isEmpty())
    }
}
