package com.ai.tinymodels.domain.model

/** A persisted chat conversation (metadata for the history list). */
data class Chat(
    val id: String,
    val title: String,
    val modelId: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isArchived: Boolean = false,
    val inferenceSettings: InferenceSettings = InferenceSettings(),
    /** Digest of older turns summarized away to fit the model's context window. */
    val compactedSummary: String? = null,
    /** Messages at or BEFORE this createdAt are covered by [compactedSummary]. */
    val compactedUpToCreatedAt: Long? = null,
    /** How many times compaction has run for this chat (observability metric). */
    val compactionCount: Int = 0,
    /** Per-chat opt-in for the model's web_search tool (global setting gates availability). */
    val webSearchEnabled: Boolean = false,
    /** Pinned chats are grouped at the top of the history list. */
    val isPinned: Boolean = false,
    val wallpaperPath: String? = null,
    /** Tools and skills this chat sends to the model (web search has its own flag). */
    val toolSelection: ChatToolSelection = ChatToolSelection.NONE
)

/** A single message within a chat. */
data class ChatMessage(
    val id: String,
    val chatId: String,
    val role: Role,
    val content: String,
    val tokenCount: Int,
    val createdAt: Long,
    val isComplete: Boolean = true,
    /** Wall-clock time when generation finished (assistant messages only). */
    val completedAt: Long? = null,
    /** Absolute path of an attached photo (user messages, multimodal models). */
    val imagePath: String? = null,
    /** Web-search sources used to produce this assistant reply, if any. */
    val webSearchSources: List<WebSearchResult> = emptyList(),
    /** Model reasoning/thinking text, when available. */
    val thinking: String = ""
) {
    enum class Role { USER, ASSISTANT, SYSTEM }
}

/** A sent prompt or completed reply in the Home activity window. */
data class ChatActivityEntry(
    val chatId: String,
    val timestamp: Long,
    val isUserMessage: Boolean,
    val estimatedTokens: Int = 0,
    val hasWebSources: Boolean = false
)

/** A chat with a preview of its last message, for the history list. */
data class ChatSummary(
    val id: String,
    val title: String,
    val modelId: String,
    val lastMessagePreview: String?,
    val updatedAt: Long,
    /** Total number of messages in this chat. */
    val messageCount: Int = 0,
    /** Pinned chats are grouped at the top of the history list. */
    val isPinned: Boolean = false
)
