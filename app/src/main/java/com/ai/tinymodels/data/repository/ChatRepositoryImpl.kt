package com.ai.tinymodels.data.repository

import com.ai.tinymodels.domain.documents.isDocument
import com.ai.tinymodels.domain.model.ChatToolSelection
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.database.ChatDao
import com.ai.tinymodels.core.inference.runtime.SessionBudget
import com.ai.tinymodels.core.database.entities.ChatEntity
import com.ai.tinymodels.core.database.entities.MessageEntity
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.domain.model.Chat
import com.ai.tinymodels.domain.model.ChatActivityEntry
import com.ai.tinymodels.domain.model.ChatMessage
import com.ai.tinymodels.domain.model.ChatSummary
import com.ai.tinymodels.domain.model.InferenceSettings
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.WebSearchSourcesCodec
import com.ai.tinymodels.domain.repository.ChatRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID
import com.ai.tinymodels.domain.model.SavedReply
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepositoryImpl @Inject constructor(
    private val chatDao: ChatDao,
    private val dispatchers: DispatcherProvider,
    private val activityCipher: ChatActivityCipher,
    private val images: GeneratedImageRepository
) : ChatRepository {

    override fun observeChatSummaries(): Flow<List<ChatSummary>> =
        chatDao.observeChatSummaries().map { rows ->
            rows.map { row ->
                ChatSummary(
                    id = row.id,
                    title = row.title,
                    modelId = row.modelId,
                    lastMessagePreview = row.lastMessagePreview,
                    updatedAt = row.updatedAt,
                    messageCount = row.messageCount,
                    isPinned = row.isPinned
                )
            }
        }

    override fun observeMessages(chatId: String): Flow<List<ChatMessage>> =
        chatDao.observeMessages(chatId).map { entities -> entities.map { it.toDomain() } }

    override suspend fun getMessages(chatId: String): List<ChatMessage> =
        withContext(dispatchers.io) { chatDao.getMessages(chatId).map { it.toDomain() } }

    override suspend fun getChat(chatId: String): Chat? =
        withContext(dispatchers.io) { chatDao.getChat(chatId)?.toDomain() }

    override fun observeChatWallpaper(chatId: String): Flow<String?> = images.observeWallpaper(chatId)

    override suspend fun setChatWallpaper(chatId: String, imageId: String?) =
        images.setChatWallpaper(chatId, imageId)

    override suspend fun createChat(
        modelId: String,
        title: String,
        defaultBackend: BackendPreference,
        webSearchEnabled: Boolean,
        toolSelection: ChatToolSelection
    ): Chat =
        withContext(dispatchers.io) {
            val now = System.currentTimeMillis()
            val entity = ChatEntity(
                chatId = UUID.randomUUID().toString(),
                title = title,
                modelId = modelId,
                createdAt = now,
                updatedAt = now,
                backend = defaultBackend.name,
                webSearchEnabled = webSearchEnabled,
                toolSelection = toolSelection.encode()
            )
            chatDao.upsertChat(entity)
            entity.toDomain()
        }

    override suspend fun renameChat(chatId: String, title: String) =
        withContext(dispatchers.io) {
            chatDao.updateChatTitle(chatId, title, System.currentTimeMillis())
        }

    override suspend fun setChatPinned(chatId: String, pinned: Boolean) =
        withContext(dispatchers.io) {
            chatDao.updateChatPinned(chatId, pinned)
        }

    override suspend fun saveCompaction(chatId: String, summary: String?, cutoffCreatedAt: Long?) =
        withContext(dispatchers.io) {
            chatDao.saveCompaction(chatId, summary, cutoffCreatedAt)
        }

    override suspend fun updateInferenceSettings(chatId: String, settings: InferenceSettings) =
        withContext(dispatchers.io) {
            chatDao.updateInferenceSettings(
                chatId, settings.backend.name, settings.temperature, settings.topK, settings.topP,
                settings.systemInstruction
            )
        }

    override suspend fun saveMessage(message: ChatMessage, activityJson: String?) =
        withContext(dispatchers.io) {
            val sealed = activityCipher.seal(message.chatId, activityJson)
            chatDao.saveMessageAndTouch(message.toEntity(), System.currentTimeMillis(), sealed)
        }

    override fun observeSavedReplies(): Flow<List<SavedReply>> = chatDao.observeSavedReplies().map { rows ->
        rows.map { SavedReply(it.modelId, it.usedAt, it.tokens, activityCipher.open(it.chatId, it.activity)) }
    }.flowOn(dispatchers.io)

    override suspend fun getReplyActivity(chatId: String): String? =
        withContext(dispatchers.io) { activityCipher.open(chatId, chatDao.getReplyActivity(chatId)) }

    override suspend fun saveReplyActivity(chatId: String, activityJson: String?) =
        withContext(dispatchers.io) {
            chatDao.updateReplyActivity(chatId, activityCipher.seal(chatId, activityJson))
        }

    override suspend fun updateWebSearchEnabled(chatId: String, enabled: Boolean) =
        withContext(dispatchers.io) {
            chatDao.updateWebSearchEnabled(chatId, enabled)
        }

    override suspend fun updateToolSelection(chatId: String, selection: ChatToolSelection) =
        withContext(dispatchers.io) {
            chatDao.updateToolSelection(chatId, selection.encode())
        }

    override suspend fun editPrompt(
        chatId: String, messageId: String, text: String, confirmedRemovalIds: List<String>?, imagePath: String?
    ): Chat? = withContext(dispatchers.io) {
        chatDao.editPrompt(
            chatId, messageId, text, SessionBudget.estimateTokens(text),
            confirmedRemovalIds, System.currentTimeMillis(), imagePath
        )?.toDomain()
    }

    override suspend fun deleteChat(chatId: String) =
        withContext(dispatchers.io) {
            chatDao.removeChatWithMessages(chatId)
            images.cleanWallpapers()
        }

    override suspend fun clearAllChats() =
        withContext(dispatchers.io) {
            chatDao.removeAllWithMessages()
            images.cleanWallpapers()
        }

    override suspend fun messageCount(chatId: String): Int =
        withContext(dispatchers.io) { chatDao.messageCount(chatId) }

    override suspend fun totalMessages(): Int =
        withContext(dispatchers.io) { chatDao.totalMessages() }

    override suspend fun chatsSince(sinceMs: Long): Int =
        withContext(dispatchers.io) { chatDao.chatsSince(sinceMs) }

    override suspend fun activitySince(sinceMs: Long): List<ChatActivityEntry> = withContext(dispatchers.io) {
        chatDao.activitySince(sinceMs).map { row ->
            ChatActivityEntry(
                chatId = row.chatId,
                timestamp = row.timestamp,
                isUserMessage = row.isUserMessage,
                estimatedTokens = row.estimatedTokens,
                hasWebSources = !row.isUserMessage && WebSearchSourcesCodec.fromJson(row.webSearchSources).any { !it.isDocument }
            )
        }
    }

    override suspend fun favoriteModelId(): String? =
        withContext(dispatchers.io) { chatDao.favoriteModelId() }

    override suspend fun totalCompactions(): Int =
        withContext(dispatchers.io) { chatDao.totalCompactions() }

    override suspend fun webSearchChats(): Int =
        withContext(dispatchers.io) { chatDao.webSearchChats() }

    // ---- Usage stats (Home dashboard) ----

    override suspend fun totalChats(): Int =
        withContext(dispatchers.io) { chatDao.totalChats() }

    override suspend fun modelsTried(): Int =
        withContext(dispatchers.io) { chatDao.modelsTried() }

    override suspend fun totalTokensGenerated(): Long =
        withContext(dispatchers.io) { chatDao.totalTokensGenerated() }

    override suspend fun getLastSessionTokensPerSecond(): Float? =
        withContext(dispatchers.io) {
            // Most recently updated chat.
            val latest = chatDao.observeChatSummaries().first().firstOrNull()
                ?: return@withContext null
            val stats = chatDao.sessionTokenStats(latest.id) ?: return@withContext null
            val durationMs = (stats.finishedAt ?: return@withContext null) -
                (stats.startedAt ?: return@withContext null)
            if (stats.totalTokens <= 0 || durationMs <= 0) return@withContext null
            stats.totalTokens.toFloat() / (durationMs / 1000f)
        }

    // ---- Mapping ----

    private fun ChatEntity.toDomain() = Chat(
        id = chatId,
        title = title,
        modelId = modelId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        wallpaperPath = wallpaperPath?.takeIf(images::validWallpaper),
                isArchived = isArchived,
                compactedSummary = compactedSummary,
                compactedUpToCreatedAt = compactedUpToCreatedAt,
                compactionCount = compactionCount,
                webSearchEnabled = webSearchEnabled,
                isPinned = isPinned,
                toolSelection = ChatToolSelection.decode(toolSelection),
                inferenceSettings = InferenceSettings(
            backend = runCatching { BackendPreference.valueOf(backend) }.getOrDefault(BackendPreference.AUTO),
            temperature = temperature,
            topK = topK,
            topP = topP,
            systemInstruction = systemInstruction
        )
    )

        private fun MessageEntity.toDomain() = ChatMessage(
        id = messageId,
        chatId = chatId,
        role = runCatching { ChatMessage.Role.valueOf(role) }
            .getOrDefault(ChatMessage.Role.USER),
        content = content,
        tokenCount = tokenCount,
        createdAt = createdAt,
        isComplete = isComplete,
        completedAt = completedAt,
        imagePath = imagePath,
        webSearchSources = WebSearchSourcesCodec.fromJson(webSearchSources),
        thinking = thinking
    )

    private fun ChatMessage.toEntity() = MessageEntity(
        messageId = id,
        chatId = chatId,
        role = role.name,
        content = content,
        tokenCount = tokenCount,
        createdAt = createdAt,
        isComplete = isComplete,
        completedAt = completedAt,
        imagePath = imagePath,
        webSearchSources = webSearchSources.takeIf { it.isNotEmpty() }?.let { WebSearchSourcesCodec.toJson(it) },
        thinking = thinking
    )
}
