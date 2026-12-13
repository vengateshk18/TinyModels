package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.inference.runtime.ChatSegment
import com.ai.tinymodels.domain.model.ChatMessage

/** Maps persisted chat messages into chat UI messages. */
object ChatMessageMapping {

    fun toUi(message: ChatMessage): UiChatMessage {
        val segments = buildList {
            if (message.thinking.isNotBlank()) {
                add(ChatSegment(ChatSegment.Type.THINKING, message.thinking))
            }
            if (message.content.isNotBlank()) {
                add(ChatSegment(ChatSegment.Type.ANSWER, message.content))
            }
        }
        return UiChatMessage(
            id = message.id,
            isUser = message.role == ChatMessage.Role.USER,
            text = message.content,
            isStreaming = false,
            isInterrupted = message.role == ChatMessage.Role.ASSISTANT && !message.isComplete,
            timestamp = message.createdAt,
            completedAt = message.completedAt,
            tokenCount = message.tokenCount.takeIf { message.isComplete },
            imagePath = message.imagePath,
            webSearchSources = message.webSearchSources,
            thinking = message.thinking,
            segments = segments
        )
    }
}
