package com.ai.tinymodels.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ai.tinymodels.core.database.entities.ChatEntity
import com.ai.tinymodels.core.database.entities.MessageEntity
import kotlinx.coroutines.flow.Flow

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

    @Query("UPDATE chats SET updatedAt = :updatedAt WHERE chatId = :chatId")
    suspend fun touchChat(chatId: String, updatedAt: Long)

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
                  ORDER BY m.createdAt DESC LIMIT 1) AS lastMessagePreview,
               (SELECT COUNT(*) FROM messages m
                  WHERE m.chatId = c.chatId) AS messageCount
        FROM chats c
        WHERE c.isArchived = 0
        ORDER BY c.isPinned DESC, c.updatedAt DESC
        """
    )
    fun observeChatSummaries(): Flow<List<ChatSummaryRow>>

    // ---- Messages ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt ASC")
    fun observeMessages(chatId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY createdAt ASC")
    suspend fun getMessages(chatId: String): List<MessageEntity>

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
