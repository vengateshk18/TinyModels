package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.ThinkingMode

/** Thinking-related UI state resolved from persisted settings. */
data class ChatThinkingState(
    val showThinking: Boolean,
    val thinkingMode: ThinkingMode,
    val rebuildSession: Boolean
)

object ChatThinkingPolicy {
    fun resolve(
        previousMode: ThinkingMode,
        settings: AppSettings,
        voiceModeActive: Boolean = false
    ): ChatThinkingState {
        // Voice replies are spoken as they stream: minutes of silent reasoning
        // before the first word defeats the point, so voice is always direct.
        val mode = if (voiceModeActive) ThinkingMode.ANSWER_ONLY else settings.thinkingMode
        return ChatThinkingState(
            showThinking = settings.showThinking,
            thinkingMode = mode,
            rebuildSession = previousMode != mode
        )
    }
}
