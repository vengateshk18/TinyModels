package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.ThinkingMode

/** Voice can either own a session or be another view of the current room. */
enum class VoiceSession { NONE, STANDALONE, SHARED_ROOM }

/** Thinking-related UI state resolved from persisted settings. */
data class ChatThinkingState(
    val showThinking: Boolean,
    val thinkingMode: ThinkingMode,
    val rebuildSession: Boolean
)

object ChatThinkingPolicy {
    fun effectiveMode(
        default: ThinkingMode,
        roomOverride: ThinkingMode?,
        voiceSession: VoiceSession
    ): ThinkingMode = if (voiceSession == VoiceSession.STANDALONE) {
        ThinkingMode.ANSWER_ONLY
    } else roomOverride ?: default

    fun resolve(
        previousMode: ThinkingMode,
        settings: AppSettings,
        voiceSession: VoiceSession = VoiceSession.NONE,
        roomOverride: ThinkingMode? = null
    ): ChatThinkingState {
        // Standalone voice favors direct replies. Room voice keeps the native
        // conversation's reasoning configuration and speaks only answer text.
        val mode = effectiveMode(settings.thinkingMode, roomOverride, voiceSession)
        return ChatThinkingState(
            showThinking = settings.showThinking,
            thinkingMode = mode,
            rebuildSession = previousMode != mode
        )
    }
}
