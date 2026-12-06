package com.ai.tinymodels.feature.chat.voice

enum class VoiceVisualState {
    NOT_READY,
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

data class HighlightedCaptionText(
    val before: String,
    val active: String,
    val after: String
)

object VoiceStateResolver {

    fun resolveState(
        isModelReady: Boolean,
        isListening: Boolean,
        isVoiceProcessing: Boolean,
        isGenerating: Boolean,
        isSpeaking: Boolean
    ): VoiceVisualState {
        if (!isModelReady) return VoiceVisualState.NOT_READY
        if (isListening) return VoiceVisualState.LISTENING
        if (isVoiceProcessing) return VoiceVisualState.THINKING
        if (isSpeaking) return VoiceVisualState.SPEAKING
        if (isGenerating) return VoiceVisualState.THINKING
        return VoiceVisualState.IDLE
    }

    fun shouldAutoListen(
        isModelReady: Boolean,
        micAvailable: Boolean,
        turnJustFinished: Boolean,
        hasStartedOnce: Boolean
    ): Boolean = isModelReady && micAvailable && turnJustFinished && hasStartedOnce

    fun shouldShowIdlePrompt(
        visualState: VoiceVisualState,
        hasCaption: Boolean,
        isStartingSpeech: Boolean
    ): Boolean = !isStartingSpeech && !hasCaption && visualState == VoiceVisualState.IDLE

    fun highlightCaption(fullText: String, activeSpokenChunk: String): HighlightedCaptionText {
        val trimmedFull = fullText.trim()
        val trimmedActive = activeSpokenChunk.trim()

        if (trimmedActive.isEmpty() || !trimmedFull.contains(trimmedActive)) {
            return HighlightedCaptionText(before = "", active = trimmedFull, after = "")
        }

        val startIndex = trimmedFull.indexOf(trimmedActive)
        val before = trimmedFull.substring(0, startIndex)
        val active = trimmedFull.substring(startIndex, startIndex + trimmedActive.length)
        val after = trimmedFull.substring(startIndex + trimmedActive.length)

        return HighlightedCaptionText(before = before, active = active, after = after)
    }
}
