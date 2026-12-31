package com.ai.tinymodels.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.ai.tinymodels.core.database.entities.ChatEntity
import com.ai.tinymodels.core.database.entities.MessageEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Dao
interface ChatDao {

    // ---- Chats ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChat(chat: ChatEntity)

    @Query("SELECT * FROM chats WHERE chatId = :chatId")
    suspend fun getChat(chatId: String): ChatEntity?

    @Query("UPDATE chats SET title = :title, updatedAt = :updatedAt WHERE chatId = :chatId")
    suspend fun updateChatTitle(chatId: String, title: String, updatedAt: Long)

    /** Pin / unpin a chat (DB v11). Does not touch `updatedAt` — pinning is not activity. */
    @Query("UPDATE chats SET isPinned = :pinned WHERE chatId = :chatId")
    suspend fun updateChatPinned(chatId: String, pinned: Boolean)

    @Query("UPDATE chats SET updatedAt = :updatedAt, replyActivity = :activity WHERE chatId = :chatId")
    suspend fun touchChat(chatId: String, updatedAt: Long, activity: String?)

    @Query("SELECT replyActivity FROM chats WHERE chatId = :chatId")
    suspend fun getReplyActivity(chatId: String): String?

    /** A stopped or failed retry must not rewrite or reorder the saved reply. */
    @Query("UPDATE chats SET replyActivity = :activity WHERE chatId = :chatId")
    suspend fun updateReplyActivity(chatId: String, activity: String?)

    /** Avoid replacing a freshly committed timeline with a stale copy of the chat row. */
    @Query(
        """UPDATE chats SET backend = :backend, temperature = :temperature, topK = :topK,
           topP = :topP, systemInstruction = :systemInstruction WHERE chatId = :chatId"""
    )
    suspend fun updateInferenceSettings(
        chatId: String, backend: String, temperature: Double, topK: Int, topP: Double, systemInstruction: String
    )

    /**
     * Persist a context-compaction digest: [summary] covers all messages
     * created at or before [cutoffCreatedAt]. Null summary clears the
     * compaction (used when the user edits/regenerates inside the region).
     */
    @Query(
        """
        UPDATE chats SET compactedSummary = :summary,
                         compactedUpToCreatedAt = CASE WHEN :summary IS NULL THEN NULL
                                                       ELSE :cutoffCreatedAt END,
                         compactionCount = CASE WHEN :summary IS NULL THEN 0
                                                ELSE compactionCount + 1 END
        WHERE chatId = :chatId
        """
    )
    suspend fun saveCompaction(chatId: String, summary: String?, cutoffCreatedAt: Long?)

    /** Per-chat opt-in for the model's web_search tool (DB v8). */
    @Query("UPDATE chats SET webSearchEnabled = :enabled WHERE chatId = :chatId")
    suspend fun updateWebSearchEnabled(chatId: String, enabled: Boolean)

    @Query("UPDATE chats SET toolSelection = :selection WHERE chatId = :chatId")
    suspend fun updateToolSelection(chatId: String, selection: String)

    @Query("DELETE FROM chats WHERE chatId = :chatId")
    suspend fun deleteChat(chatId: String)

    @Query("DELETE FROM messages")
    suspend fun deleteAllMessages()

    @Query("DELETE FROM chats")
    suspend fun deleteAllChats()

    /**
     * Chats for the history list, each with a preview of its latest message
     * and its message count. Ordered by most recently active.
     */
    @Query(
        """
        SELECT c.chatId AS id, c.title AS title, c.modelId AS modelId,
               c.updatedAt AS updatedAt, c.isPinned AS isPinned,
               (SELECT m.content FROM messages m
                  WHERE m.chatId = c.chatId
                  ORDER BY m.createdAt DESC, m.rowid DESC LIMIT 1) AS lastMessagePreview,
               (SELECT COUNT(*) FROM messages m
                  WHERE m.chatId = c.chatId) AS messageCount
        FROM chats c
        WHERE c.isArchived = 0
        ORDER BY c.isPinned DESC, c.updatedAt DESC
        """
    )
    fun observeChatSummaries(): Flow<List<ChatSummaryRow>>

    /** Includes archived chats. Storage doesn't need message previews or encrypted bodies. */
    @Query("""
        SELECT c.chatId, c.title,
            (SELECT COUNT(*) FROM messages m WHERE m.chatId = c.chatId) AS messageCount
        FROM chats c ORDER BY c.updatedAt DESC
    """)
    suspend fun storageChats(): List<StorageChatRow>

    @Query("SELECT DISTINCT imagePath FROM messages WHERE imagePath IS NOT NULL AND (:chatId IS NULL OR chatId = :chatId)")
    suspend fun imagePaths(chatId: String?): List<String>

    @Query("UPDATE messages SET imagePath = NULL WHERE imagePath IS NOT NULL")
    suspend fun detachImages()

    @Transaction
    suspend fun removeChatWithMessages(chatId: String) {
        deleteMessagesForChat(chatId)
        deleteChat(chatId)
    }

    @Transaction
    suspend fun removeAllWithMessages() {
        deleteAllMessages()
        deleteAllChats()
    }

    // ---- Messages ----

    // An update must not reinsert the row: rowid is the tie breaker when
    // prompt and reply share the same millisecond.
    @Upsert
    suspend fun upsertMessage(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt ASC, rowid ASC")
    fun observeMessages(chatId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt ASC, rowid ASC")
    suspend fun getMessages(chatId: String): List<MessageEntity>

    /** No partially saved answer if updating its chat fails. */
    @Transaction
    suspend fun saveMessageAndTouch(message: MessageEntity, now: Long, activity: String?) {
        upsertMessage(message)
        // A newly committed prompt invalidates the prior activity, even if
        // the process dies before the assistant has time to reply.
        touchChat(message.chatId, now, activity)
    }

    /**
     * A null confirmation means copy, never delete. For an in-place edit the
     * exact suffix must still be the one the user approved in the dialog.
     * Re-read it inside this transaction, including any concurrent writes.
     */
    @Transaction
    suspend fun editPrompt(
        chatId: String,
        messageId: String,
        text: String,
        tokenCount: Int,
        confirmedRemovalIds: List<String>?,
        now: Long,
        imagePath: String?
    ): ChatEntity? {
        val source = getChat(chatId) ?: return null
        val messages = getMessages(chatId)
        val index = messages.indexOfFirst { it.messageId == messageId && it.role == "USER" }
        if (index < 0) return null
        val prompt = messages[index].copy(content = text, tokenCount = tokenCount, imagePath = imagePath)
        val base = if (source.compactedUpToCreatedAt?.let { prompt.createdAt <= it } == true) {
            source.copy(compactedSummary = null, compactedUpToCreatedAt = null, compactionCount = 0)
        } else source

        if (confirmedRemovalIds != null) {
            val suffix = messages.drop(index + 1).map { it.messageId }
            if (suffix != confirmedRemovalIds) return null
            // A chat is named after its first question until the user gives it a name.
            val named = index == 0 && source.title == messages[index].content.take(40) && text.isNotBlank()
            val chat = base.copy(title = if (named) text.take(40) else source.title, updatedAt = now, replyActivity = null)
            upsertChat(chat)
            upsertMessage(prompt)
            suffix.forEach { deleteMessage(it) }
            return chat
        }

        val fork = base.copy(
            chatId = UUID.randomUUID().toString(), title = text.take(40),
            createdAt = now, updatedAt = now, isPinned = false, isArchived = false, replyActivity = null
        )
        upsertChat(fork)
        // Photos are immutable app-wide files. Copy their references, not the bytes.
        for (message in messages.take(index) + prompt) {
            upsertMessage(message.copy(
                chatId = fork.chatId, messageId = UUID.randomUUID().toString()
            ))
        }
        return fork
    }

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun deleteMessagesForChat(chatId: String)

    @Query("DELETE FROM messages WHERE messageId = :messageId")
    suspend fun deleteMessage(messageId: String)

    @Query("SELECT COUNT(*) FROM messages WHERE chatId = :chatId")
    suspend fun messageCount(chatId: String): Int

    /** Total messages across all chats (for the Home dashboard). */
    @Query("SELECT COUNT(*) FROM messages")
    suspend fun totalMessages(): Int

    /** Chats created since [sinceMs] (Home "this week" metric). */
    @Query("SELECT COUNT(*) FROM chats WHERE createdAt >= :sinceMs")
    suspend fun chatsSince(sinceMs: Long): Int

    @Query(
        """
        SELECT m.chatId,
               CASE WHEN m.role = 'USER' THEN m.createdAt ELSE COALESCE(m.completedAt, m.createdAt) END AS timestamp,
               m.role = 'USER' AS isUserMessage,
               m.tokenCount AS estimatedTokens,
               m.webSearchSources
        FROM chats c
        INNER JOIN messages m ON m.chatId = c.chatId
        WHERE c.isArchived = 0 AND (
            (m.role = 'USER' AND m.createdAt >= :sinceMs)
            OR (m.role = 'ASSISTANT' AND m.isComplete = 1 AND COALESCE(m.completedAt, m.createdAt) >= :sinceMs)
        )
        """
    )
    suspend fun activitySince(sinceMs: Long): List<ChatActivityRow>

    /** Most-chatted model id, or null when no chats exist. */
    @Query("SELECT modelId FROM chats GROUP BY modelId ORDER BY COUNT(*) DESC LIMIT 1")
    suspend fun favoriteModelId(): String?

    /** Total compactions run across all chats (observability metric). */
    @Query("SELECT COALESCE(SUM(compactionCount), 0) FROM chats")
    suspend fun totalCompactions(): Int

    /** Chats with web search enabled (feature-adoption metric). */
    @Query("SELECT COUNT(*) FROM chats WHERE webSearchEnabled = 1")
    suspend fun webSearchChats(): Int

    // ---- Usage stats (Home dashboard) ----

    @Query("SELECT COUNT(*) FROM chats")
    suspend fun totalChats(): Int

    @Query("SELECT COUNT(DISTINCT modelId) FROM chats")
    suspend fun modelsTried(): Int

    @Query("SELECT COALESCE(SUM(tokenCount), 0) FROM messages")
    suspend fun totalTokensGenerated(): Long

    /** The last reply of every chat, for how much and how fast each model was used. [SavedReplyRow.activity] is sealed. */
    @Query(
        """
        SELECT c.chatId AS chatId, c.modelId AS modelId, c.updatedAt AS usedAt, c.replyActivity AS activity,
               COALESCE((SELECT CASE WHEN m.isComplete = 1 THEN m.tokenCount ELSE 0 END FROM messages m
                         WHERE m.chatId = c.chatId AND m.role = 'ASSISTANT' ORDER BY m.createdAt DESC LIMIT 1), 0) AS tokens
        FROM chats c
        """
    )
    fun observeSavedReplies(): Flow<List<SavedReplyRow>>

    /**
     * Token + timing totals for one chat's completed assistant messages —
     * used to compute average generation speed (tokens/sec).
     */
    @Query(
        """
        SELECT COALESCE(SUM(tokenCount), 0) AS totalTokens,
               MIN(createdAt) AS startedAt,
               MAX(completedAt) AS finishedAt
        FROM messages
        WHERE chatId = :chatId
          AND role = 'ASSISTANT'
          AND completedAt IS NOT NULL
        """
    )
    suspend fun sessionTokenStats(chatId: String): SessionTokenStatsRow?
}

/** Projection for [ChatDao.observeSavedReplies]. */
data class SavedReplyRow(val chatId: String, val modelId: String, val usedAt: Long, val tokens: Int, val activity: String?)

/** Projection for [ChatDao.sessionTokenStats]. */
data class SessionTokenStatsRow(
    val totalTokens: Long,
    val startedAt: Long?,
    val finishedAt: Long?
)

/** Message metadata needed for Home's daily activity, without message text. */
data class ChatActivityRow(
    val chatId: String,
    val timestamp: Long,
    val isUserMessage: Boolean,
    val estimatedTokens: Int,
    val webSearchSources: String?
)

/** Projection for [ChatDao.observeChatSummaries]. */
data class ChatSummaryRow(
    val id: String,
    val title: String,
    val modelId: String,
    val lastMessagePreview: String?,
    val updatedAt: Long,
    val messageCount: Int,
    val isPinned: Boolean
)

data class StorageChatRow(val chatId: String, val title: String, val messageCount: Int)
