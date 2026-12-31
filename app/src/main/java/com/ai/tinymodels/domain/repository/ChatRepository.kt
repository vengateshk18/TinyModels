package com.ai.tinymodels.domain.repository

import com.ai.tinymodels.domain.model.ChatToolSelection
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.Chat
import com.ai.tinymodels.domain.model.ChatActivityEntry
import com.ai.tinymodels.domain.model.ChatMessage
import com.ai.tinymodels.domain.model.ChatSummary
import com.ai.tinymodels.domain.model.InferenceSettings
import kotlinx.coroutines.flow.Flow

interface ChatRepository {

    fun observeChatSummaries(): Flow<List<ChatSummary>>

    fun observeMessages(chatId: String): Flow<List<ChatMessage>>

    /** How the last reply of every chat went. */
    fun observeSavedReplies(): Flow<List<com.ai.tinymodels.domain.model.SavedReply>> = kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun getMessages(chatId: String): List<ChatMessage>

    suspend fun getChat(chatId: String): Chat?

    /** A null value follows the global chat background. */
    fun observeChatWallpaper(chatId: String): Flow<String?> = kotlinx.coroutines.flow.flowOf(null)

    /** A gallery ID creates a private copy; null restores the global background. */
    suspend fun setChatWallpaper(chatId: String, imageId: String?) {
        throw UnsupportedOperationException("This repository does not support chat wallpapers")
    }

    /**
     * Creates a chat and returns its id. [webSearchEnabled] carries the
     * pre-first-message UI toggle into the row — the per-chat flag the
     * web_search tool registration is gated on.
     */
    suspend fun createChat(
        modelId: String,
        title: String,
        defaultBackend: BackendPreference = BackendPreference.AUTO,
        webSearchEnabled: Boolean = false,
        toolSelection: ChatToolSelection = ChatToolSelection.NONE
    ): Chat

    suspend fun renameChat(chatId: String, title: String)

    /**
     * Pin or unpin a chat. Pinned chats are listed above unpinned ones,
     * each group still ordered by most recently active.
     */
    suspend fun setChatPinned(chatId: String, pinned: Boolean)

    /** Update the per-session inference settings for a chat. */
    suspend fun updateInferenceSettings(chatId: String, settings: InferenceSettings)

    /**
     * Persist a context-compaction digest for a chat: [summary] covers all
     * messages created at or before [cutoffCreatedAt]. Pass a null summary
     * to clear the compaction (e.g. when the user edits a summarized turn).
     */
    suspend fun saveCompaction(chatId: String, summary: String?, cutoffCreatedAt: Long?)

    /** Commit the message and its terminal activity together. A new prompt clears the previous snapshot. */
    suspend fun saveMessage(message: ChatMessage, activityJson: String? = null)

    /** Read the latest terminal attempt on room entry only. */
    suspend fun getReplyActivity(chatId: String): String?

    /** Record an attempt with no new message, including a cancelled or failed retry. */
    suspend fun saveReplyActivity(chatId: String, activityJson: String?)

    /** Per-chat opt-in for the model's web_search tool. */
    suspend fun updateWebSearchEnabled(chatId: String, enabled: Boolean)

    /** Per-chat tools and skills sent to the model. */
    suspend fun updateToolSelection(chatId: String, selection: ChatToolSelection)

    /** Copy the prefix to a new chat unless the exact messages to remove were confirmed. */
    suspend fun editPrompt(
        chatId: String, messageId: String, text: String, confirmedRemovalIds: List<String>?, imagePath: String?
    ): Chat?

    suspend fun deleteChat(chatId: String)

    /** Delete ALL chats and their messages. Used by Settings → Clear chat history. */
    suspend fun clearAllChats()

    suspend fun messageCount(chatId: String): Int

    /** Total messages across all chats. */
    suspend fun totalMessages(): Int

    /** Chats created since [sinceMs] (epoch millis). */
    suspend fun chatsSince(sinceMs: Long): Int

    /** Sent prompts and completed replies in non-archived chats since [sinceMs]. */
    suspend fun activitySince(sinceMs: Long): List<ChatActivityEntry>

    /** Most-chatted model id, or null when no chats exist. */
    suspend fun favoriteModelId(): String?

    /** Total compactions run across all chats. */
    suspend fun totalCompactions(): Int

    /** Chats with web search enabled. */
    suspend fun webSearchChats(): Int

    // ---- Usage stats (Home dashboard) ----

    /** Total number of chats ever created (excluding archived). */
    suspend fun totalChats(): Int

    /** Distinct models the user has actually chatted with. */
    suspend fun modelsTried(): Int

    /** Sum of tokenCount across all messages. */
    suspend fun totalTokensGenerated(): Long

    /**
     * Average generation speed (tokens/sec) of the most recent chat, computed
     * from its completed assistant messages. Null when not computable
     * (no messages or zero duration).
     */
    suspend fun getLastSessionTokensPerSecond(): Float?
}
