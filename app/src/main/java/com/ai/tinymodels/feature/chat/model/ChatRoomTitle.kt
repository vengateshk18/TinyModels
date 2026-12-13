package com.ai.tinymodels.feature.chat.model

/** Models can change during a chat; the header identifies the conversation itself. */
internal fun ChatUiState.roomTitle(fallback: String): String =
    chats.firstOrNull { it.id == activeChatId }?.title?.trim()?.takeIf(String::isNotEmpty)
        ?: fallback
