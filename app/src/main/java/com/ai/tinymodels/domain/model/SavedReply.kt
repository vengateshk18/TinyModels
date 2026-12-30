package com.ai.tinymodels.domain.model

/** The last finished reply of one chat: its size, and how it went by as saved with the chat. No text. */
data class SavedReply(val modelId: String, val usedAt: Long, val tokens: Int, val activity: String?)
