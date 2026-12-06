package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.feature.chat.model.UiChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCaptionPolicyTest {

    @Test
    fun `formatSubtitleWindow keeps last N lines`() {
        val text = "Line 1\nLine 2\nLine 3\nLine 4"
        val windowed = VoiceCaptionPolicy.formatSubtitleWindow(text, maxLines = 2)
        assertEquals("Line 3\nLine 4", windowed)
    }

    @Test
    fun `formatSubtitleWindow returns full text if lines less than max`() {
        val text = "Hello world"
        val windowed = VoiceCaptionPolicy.formatSubtitleWindow(text, maxLines = 2)
        assertEquals("Hello world", windowed)
    }

    @Test
    fun `formatSubtitleWindow handles empty text`() {
        assertEquals("", VoiceCaptionPolicy.formatSubtitleWindow("   ", maxLines = 2))
    }

    @Test
    fun `activeCaption shows partial user transcript when listening`() {
        val caption = VoiceCaptionPolicy.activeCaption(
            messages = emptyList(),
            isListening = true,
            partialTranscript = "What is the capital of France?",
            isGenerating = false,
            isSpeaking = false
        )
        assertTrue(caption.isVisible)
        assertTrue(caption.isUser)
        assertEquals("What is the capital of France?", caption.text)
    }

    @Test
    fun `activeCaption shows user message when generating`() {
        val messages = listOf(
            UiChatMessage(id = "1", isUser = true, text = "Tell me a joke")
        )
        val caption = VoiceCaptionPolicy.activeCaption(
            messages = messages,
            isListening = false,
            partialTranscript = "",
            isGenerating = true,
            isSpeaking = false
        )
        assertTrue(caption.isVisible)
        assertTrue(caption.isUser)
        assertEquals("Tell me a joke", caption.text)
    }

    @Test
    fun `activeCaption shows last lines of assistant message when generating or speaking`() {
        val messages = listOf(
            UiChatMessage(id = "1", isUser = true, text = "Tell me a joke"),
            UiChatMessage(
                id = "2",
                isUser = false,
                text = "Why did the chicken cross the road?\nTo get to the other side!",
                isStreaming = true
            )
        )
        val caption = VoiceCaptionPolicy.activeCaption(
            messages = messages,
            isListening = false,
            partialTranscript = "",
            isGenerating = true,
            isSpeaking = true
        )
        assertTrue(caption.isVisible)
        assertFalse(caption.isUser)
        assertEquals("Why did the chicken cross the road?\nTo get to the other side!", caption.text)
    }

    @Test
    fun `activeCaption is invisible when idle and no active stream or speech`() {
        val caption = VoiceCaptionPolicy.activeCaption(
            messages = emptyList(),
            isListening = false,
            partialTranscript = "",
            isGenerating = false,
            isSpeaking = false
        )
        assertFalse(caption.isVisible)
    }

    @Test
    fun `synchronizedCaption prefers active spoken chunk when TTS is speaking`() {
        val messages = listOf(
            UiChatMessage(id = "1", isUser = true, text = "Tell me a joke"),
            UiChatMessage(
                id = "2",
                isUser = false,
                text = "Sentence one. Sentence two.",
                isStreaming = true
            )
        )
        val caption = VoiceCaptionPolicy.synchronizedCaption(
            messages = messages,
            isListening = false,
            partialTranscript = "",
            isGenerating = true,
            isSpeaking = true,
            activeSpokenChunk = "Sentence two."
        )

        assertTrue(caption.isVisible)
        assertFalse(caption.isUser)
        assertEquals("Sentence two.", caption.text)
    }

    @Test
    fun `synchronizedCaption keeps the user question while the answer is still empty`() {
        val messages = listOf(
            UiChatMessage(id = "1", isUser = true, text = "Tell me a joke"),
            UiChatMessage(id = "2", isUser = false, text = "", isStreaming = true)
        )
        val caption = VoiceCaptionPolicy.synchronizedCaption(
            messages = messages,
            isListening = false,
            partialTranscript = "",
            isGenerating = true,
            isSpeaking = false,
            activeSpokenChunk = ""
        )

        assertTrue(caption.isVisible)
        assertTrue(caption.isUser)
        assertEquals("Tell me a joke", caption.text)
    }

    @Test
    fun `synchronizedCaption keeps the last two spoken chunks visible`() {
        val messages = listOf(
            UiChatMessage(id = "1", isUser = true, text = "Tell me a joke"),
            UiChatMessage(
                id = "2",
                isUser = false,
                text = "One. Two. Three.",
                isStreaming = true
            )
        )
        val caption = VoiceCaptionPolicy.synchronizedCaption(
            messages = messages,
            isListening = false,
            partialTranscript = "",
            isGenerating = true,
            isSpeaking = true,
            activeSpokenChunk = "Three.",
            spokenChunks = listOf("One.", "Two.", "Three.")
        )

        assertTrue(caption.isVisible)
        assertEquals("Two.\nThree.", caption.text)
    }

    @Test
    fun `synchronizedCaption keeps the partial transcript visible while processing`() {
        val caption = VoiceCaptionPolicy.synchronizedCaption(
            messages = emptyList(),
            isListening = false,
            isVoiceProcessing = true,
            partialTranscript = "What is the capital",
            isGenerating = false,
            isSpeaking = false,
            activeSpokenChunk = ""
        )

        assertTrue(caption.isVisible)
        assertTrue(caption.isUser)
        assertEquals("What is the capital", caption.text)
    }

    @Test
    fun `synchronizedCaption shows the recognized transcript before generation starts`() {
        val caption = VoiceCaptionPolicy.synchronizedCaption(
            messages = emptyList(),
            isListening = false,
            partialTranscript = "",
            isGenerating = false,
            isSpeaking = false,
            activeSpokenChunk = "",
            pendingUserTranscript = "What is the capital of France?"
        )

        assertTrue(caption.isVisible)
        assertTrue(caption.isUser)
        assertEquals("What is the capital of France?", caption.text)
    }

    @Test
    fun `synchronizedCaption strips markdown from the user transcript`() {
        val caption = VoiceCaptionPolicy.synchronizedCaption(
            messages = emptyList(),
            isListening = true,
            partialTranscript = "What is **Kotlin**?",
            isGenerating = false,
            isSpeaking = false,
            activeSpokenChunk = ""
        )

        assertTrue(caption.isVisible)
        assertTrue(caption.isUser)
        assertEquals("What is Kotlin?", caption.text)
    }

    @Test
    fun `synchronizedCaption strips markdown from assistant captions`() {
        val messages = listOf(
            UiChatMessage(id = "1", isUser = true, text = "Explain"),
            UiChatMessage(
                id = "2",
                isUser = false,
                text = "## Heading\n**Bold** answer.",
                isStreaming = true
            )
        )
        val caption = VoiceCaptionPolicy.synchronizedCaption(
            messages = messages,
            isListening = false,
            partialTranscript = "",
            isGenerating = true,
            isSpeaking = false,
            activeSpokenChunk = ""
        )

        assertTrue(caption.isVisible)
        assertFalse(caption.isUser)
        assertEquals("Heading\nBold answer.", caption.text)
    }

    private fun speakingCaption(chunks: List<String>): VoiceCaption =
        VoiceCaptionPolicy.synchronizedCaption(
            messages = listOf(UiChatMessage(id = "a", isUser = false, text = chunks.joinToString(" "))),
            isListening = false,
            partialTranscript = "",
            isGenerating = false,
            isSpeaking = true,
            activeSpokenChunk = chunks.last(),
            spokenChunks = chunks
        )

    @Test
    fun `caption always includes the chunk being spoken even when long`() {
        val previous = "Earlier sentence that was already read aloud to the user."
        val current = "word ".repeat(40).trim()

        val caption = speakingCaption(listOf(previous, current))

        assertTrue(caption.text.endsWith(current))
    }

    @Test
    fun `caption drops older chunks that would overflow the caption area`() {
        val previous = "x".repeat(100)
        val current = "y".repeat(100)

        val caption = speakingCaption(listOf(previous, current))

        assertEquals(current, caption.text)
    }

    @Test
    fun `caption keeps the previous chunk when both fit`() {
        val caption = speakingCaption(listOf("First part.", "Second part."))

        assertEquals("First part.\nSecond part.", caption.text)
    }
}
