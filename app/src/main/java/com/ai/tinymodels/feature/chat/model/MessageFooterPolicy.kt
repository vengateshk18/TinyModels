package com.ai.tinymodels.feature.chat.model

/** Pure rules for message footer actions. */
object MessageFooterPolicy {

    fun canShowSources(message: UiChatMessage): Boolean =
        !message.isUser && !message.isStreaming && message.webSearchSources.isNotEmpty()
}
