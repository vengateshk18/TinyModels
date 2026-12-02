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
    fun resolve(previousMode: ThinkingMode, settings: AppSettings): ChatThinkingState =
        ChatThinkingState(
            showThinking = settings.showThinking,
            thinkingMode = settings.thinkingMode,
            rebuildSession = previousMode != settings.thinkingMode
        )
}
