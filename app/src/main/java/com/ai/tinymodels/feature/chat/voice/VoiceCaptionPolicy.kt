package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.feature.chat.model.UiChatMessage

data class VoiceCaption(
    val text: String,
    val isUser: Boolean,
    val isVisible: Boolean
)

object VoiceCaptionPolicy {

    /**
     * Formats cumulative stream or text into a floating caption subtitle window
     * containing at most [maxLines] lines.
     */
    fun formatSubtitleWindow(text: String, maxLines: Int = 2): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return ""
        val recentLines = lines.takeLast(maxLines)
        return recentLines.joinToString("\n")
    }

    /**
     * Determines the active caption to display based on current user input and assistant output.
     */
    fun activeCaption(
        messages: List<UiChatMessage>,
        isListening: Boolean,
        partialTranscript: String,
        isGenerating: Boolean,
        isSpeaking: Boolean
    ): VoiceCaption {
        if (isListening && partialTranscript.isNotBlank()) {
            return VoiceCaption(
                text = VoiceTextFormatter.toPlainText(partialTranscript),
                isUser = true,
                isVisible = true
            )
        }

        val lastMessage = messages.lastOrNull()
        if (lastMessage != null && lastMessage.isUser && (isListening || isGenerating)) {
            return VoiceCaption(
                text = VoiceTextFormatter.toPlainText(lastMessage.text),
                isUser = true,
                isVisible = true
            )
        }

        if (lastMessage != null && !lastMessage.isUser && (isGenerating || isSpeaking || lastMessage.isStreaming)) {
            val windowText = VoiceCaptionPolicy.formatSubtitleWindow(
                VoiceTextFormatter.toPlainText(lastMessage.text)
            )
            if (windowText.isNotEmpty()) {
                return VoiceCaption(
                    text = windowText,
                    isUser = false,
                    isVisible = true
                )
            }
        }

        return VoiceCaption(text = "", isUser = false, isVisible = false)
    }

    /**
     * Determines the active caption perfectly synchronized with current TTS speech chunk.
     */
    fun synchronizedCaption(
        messages: List<UiChatMessage>,
        isListening: Boolean,
        partialTranscript: String,
        isGenerating: Boolean,
        isSpeaking: Boolean,
        activeSpokenChunk: String,
        spokenChunks: List<String> = emptyList(),
        pendingUserTranscript: String = "",
        isVoiceProcessing: Boolean = false
    ): VoiceCaption {
        if (partialTranscript.isNotBlank() && (isListening || isVoiceProcessing)) {
            return VoiceCaption(
                text = VoiceTextFormatter.toPlainText(partialTranscript),
                isUser = true,
                isVisible = true
            )
        }

        if (pendingUserTranscript.isNotBlank()) {
            return VoiceCaption(
                text = VoiceTextFormatter.toPlainText(pendingUserTranscript),
                isUser = true,
                isVisible = true
            )
        }

        val lastMessage = messages.lastOrNull()
        if (lastMessage != null && lastMessage.isUser && (isListening || isGenerating)) {
            return VoiceCaption(
                text = VoiceTextFormatter.toPlainText(lastMessage.text),
                isUser = true,
                isVisible = true
            )
        }

        if (lastMessage != null && !lastMessage.isUser && (isGenerating || isSpeaking || lastMessage.isStreaming)) {
            if (lastMessage.text.isBlank() && isGenerating) {
                messages.lastOrNull { it.isUser }?.let {
                    return VoiceCaption(
                        text = VoiceTextFormatter.toPlainText(it.text),
                        isUser = true,
                        isVisible = true
                    )
                }
            }
            val activeChunkTrimmed = VoiceTextFormatter.toPlainText(activeSpokenChunk, forSpeech = true)
            if (spokenChunks.isNotEmpty()) {
                val windowText = VoiceCaptionPolicy.formatSubtitleWindow(
                    recentWithinBudget(
                        spokenChunks.map { VoiceTextFormatter.toPlainText(it, forSpeech = true) }
                    ).joinToString("\n")
                )
                if (windowText.isNotEmpty()) {
                    return VoiceCaption(text = windowText, isUser = false, isVisible = true)
                }
            }
            if (activeChunkTrimmed.isNotEmpty()) {
                return VoiceCaption(text = activeChunkTrimmed, isUser = false, isVisible = true)
            }
            val windowText = VoiceCaptionPolicy.formatSubtitleWindow(
                VoiceTextFormatter.toPlainText(lastMessage.text)
            )
            if (windowText.isNotEmpty()) {
                return VoiceCaption(text = windowText, isUser = false, isVisible = true)
            }
        }

        return VoiceCaption(text = "", isUser = false, isVisible = false)
    }

    fun captionFadeOutDelayMillis(): Long = 2_500L

    /** The caption area is fixed-size; more text than this clips the line being spoken. */
    const val CAPTION_CHAR_BUDGET = 160

    /**
     * Keeps the newest chunks that fit [budget]. The newest chunk is the one
     * being spoken, so it is always kept; older ones are dropped first.
     */
    fun recentWithinBudget(chunks: List<String>, budget: Int = CAPTION_CHAR_BUDGET): List<String> {
        val kept = ArrayDeque<String>()
        var used = 0
        for (chunk in chunks.asReversed()) {
            val cost = chunk.length + if (kept.isEmpty()) 0 else 1
            if (kept.isNotEmpty() && used + cost > budget) break
            kept.addFirst(chunk)
            used += cost
        }
        return kept.toList()
    }
}
