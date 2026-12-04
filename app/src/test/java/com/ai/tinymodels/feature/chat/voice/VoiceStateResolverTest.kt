package com.ai.tinymodels.feature.chat.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceStateResolverTest {

    @Test
    fun `resolveState correctly maps current flags to visual states`() {
        assertEquals(
            VoiceVisualState.NOT_READY,
            VoiceStateResolver.resolveState(
                isModelReady = false,
                isListening = false,
                isVoiceProcessing = false,
                isGenerating = false,
                isSpeaking = false
            )
        )
        assertEquals(
            VoiceVisualState.LISTENING,
            VoiceStateResolver.resolveState(
                isModelReady = true,
                isListening = true,
                isVoiceProcessing = false,
                isGenerating = false,
                isSpeaking = false
            )
        )
        assertEquals(
            VoiceVisualState.THINKING,
            VoiceStateResolver.resolveState(
                isModelReady = true,
                isListening = false,
                isVoiceProcessing = true,
                isGenerating = false,
                isSpeaking = false
            )
        )
        assertEquals(
            VoiceVisualState.THINKING,
            VoiceStateResolver.resolveState(
                isModelReady = true,
                isListening = false,
                isVoiceProcessing = false,
                isGenerating = true,
                isSpeaking = false
            )
        )
        assertEquals(
            VoiceVisualState.SPEAKING,
            VoiceStateResolver.resolveState(
                isModelReady = true,
                isListening = false,
                isVoiceProcessing = false,
                isGenerating = true,
                isSpeaking = true
            )
        )
        assertEquals(
            VoiceVisualState.IDLE,
            VoiceStateResolver.resolveState(
                isModelReady = true,
                isListening = false,
                isVoiceProcessing = false,
                isGenerating = false,
                isSpeaking = false
            )
        )
    }

    @Test
    fun `shouldAutoListen triggers only when turn is completed and mic is available`() {
        assertTrue(
            VoiceStateResolver.shouldAutoListen(
                isModelReady = true,
                micAvailable = true,
                turnJustFinished = true,
                hasStartedOnce = true
            )
        )
        assertFalse(
            VoiceStateResolver.shouldAutoListen(
                isModelReady = false,
                micAvailable = true,
                turnJustFinished = true,
                hasStartedOnce = true
            )
        )
        assertFalse(
            VoiceStateResolver.shouldAutoListen(
                isModelReady = true,
                micAvailable = false,
                turnJustFinished = true,
                hasStartedOnce = true
            )
        )
        assertFalse(
            VoiceStateResolver.shouldAutoListen(
                isModelReady = true,
                micAvailable = true,
                turnJustFinished = false,
                hasStartedOnce = true
            )
        )
    }

    @Test
    fun `auto listen never starts before the user has opened the mic once`() {
        assertFalse(
            VoiceStateResolver.shouldAutoListen(
                isModelReady = true,
                micAvailable = true,
                turnJustFinished = true,
                hasStartedOnce = false
            )
        )
    }

    @Test
    fun `idle prompt is hidden while the voice turn is processing`() {
        assertTrue(
            VoiceStateResolver.shouldShowIdlePrompt(
                visualState = VoiceVisualState.IDLE,
                hasCaption = false,
                isStartingSpeech = false
            )
        )
        assertFalse(
            VoiceStateResolver.shouldShowIdlePrompt(
                visualState = VoiceVisualState.THINKING,
                hasCaption = false,
                isStartingSpeech = false
            )
        )
        assertFalse(
            VoiceStateResolver.shouldShowIdlePrompt(
                visualState = VoiceVisualState.IDLE,
                hasCaption = true,
                isStartingSpeech = false
            )
        )
        assertFalse(
            VoiceStateResolver.shouldShowIdlePrompt(
                visualState = VoiceVisualState.IDLE,
                hasCaption = false,
                isStartingSpeech = true
            )
        )
    }

    @Test
    fun `highlightCaption splits full text into before, active and after segments`() {
        val full = "Hello world. This is a test."
        val active = "This is a test."
        val result = VoiceStateResolver.highlightCaption(full, active)

        assertEquals("Hello world. ", result.before)
        assertEquals("This is a test.", result.active)
        assertEquals("", result.after)
    }

    @Test
    fun `highlightCaption fallback when active chunk not found`() {
        val full = "Hello world."
        val result = VoiceStateResolver.highlightCaption(full, "something else")

        assertEquals("", result.before)
        assertEquals("Hello world.", result.active)
        assertEquals("", result.after)
    }
}
