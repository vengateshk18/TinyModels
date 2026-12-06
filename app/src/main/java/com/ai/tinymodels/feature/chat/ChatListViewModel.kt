package com.ai.tinymodels.feature.chat

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.model.ChatSummary
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.feature.chat.model.ChatListItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Lightweight ViewModel for the Chat tab. Observes the chat-session list
 * and can create new chats. The full per-session chat logic lives in
 * [ChatViewModel] (scoped to a chatId via SavedStateHandle in N3).
 */
@HiltViewModel
class ChatListViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chatRepository: ChatRepository,
    private val modelRepository: ModelRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val importedModelNames = modelRepository.observeDownloadedFiles()
        .map { files ->
            files.filter { it.isImported }.associate { it.modelId to it.fileName.modelFileDisplayName() }
        }
        .distinctUntilChanged()

    /** Chat sessions for the list: pinned first, then most recently active. */
    val chats: StateFlow<List<ChatListItem>> =
        chatRepository.observeChatSummaries()
            .combine(importedModelNames) { summaries, names ->
                summaries.map { it.toListItem(names[it.modelId]) }.sortedForDisplay()
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Downloaded models — needed to pick a default model for new chats. */
    val downloadedModels = modelRepository.observeDownloadedModels()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Navigate to a new chat room without creating a DB row.
     *
     * The actual [chatRepository.createChat] call is deferred until the user
     * sends their first message inside [ChatViewModel]. This prevents empty
     * "ghost" sessions from appearing in the history list every time the user
     * taps the FAB without typing anything.
     *
     * We still validate that at least one model is downloaded before navigating,
     * so the room screen can immediately prompt the user to select a model.
     */
    fun createNewChat(onCreated: (String) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            val models = modelRepository.observeDownloadedModels().first()
            if (models.isEmpty()) {
                onError(context.getString(R.string.chat_error_download_model_first))
                return@launch
            }
            // Navigate with a sentinel id that tells ChatViewModel to start fresh
            // without an existing DB row.
            onCreated(NEW_CHAT_SENTINEL)
        }
    }

    companion object {
        /** Sentinel used by navigation to indicate "open a blank new chat room". */
        const val NEW_CHAT_SENTINEL = "new"
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch { chatRepository.deleteChat(chatId) }
    }

    fun renameChat(chatId: String, title: String) {
        val sanitized = sanitizeChatTitle(title) ?: return
        viewModelScope.launch { chatRepository.renameChat(chatId, sanitized) }
    }

    fun togglePin(chat: ChatListItem) {
        viewModelScope.launch { chatRepository.setChatPinned(chat.id, !chat.isPinned) }
    }

    private fun ChatSummary.toListItem(importedModelName: String?) = ChatListItem(
        id = id,
        title = title,
        preview = lastMessagePreview,
        updatedAt = updatedAt,
        modelId = modelId,
        messageCount = messageCount,
        isPinned = isPinned,
        modelDisplayName = importedModelName ?: modelId.substringAfterLast('/')
    )
}

/** Maximum length of a user-entered chat title. */
internal const val MAX_CHAT_TITLE_LENGTH = 60

/**
 * Normalize a user-entered chat title for storage.
 *
 * Trims the ends, collapses any run of whitespace (including newlines) into a
 * single space, caps the length, and returns null when nothing is left — so
 * callers can reject blank input without persisting an empty title.
 */
internal fun sanitizeChatTitle(raw: String): String? {
    val normalized = raw.trim().replace(Regex("\\s+"), " ")
    if (normalized.isEmpty()) return null
    return normalized.take(MAX_CHAT_TITLE_LENGTH).trimEnd()
}

/**
 * Pinned chats first, then most recently active within each group.
 *
 * Kept here (rather than only in SQL) so the ordering is unit-testable, and so
 * a pin toggle reorders the list immediately without a database round-trip
 * being required to observe the change.
 */
internal fun List<ChatListItem>.sortedForDisplay(): List<ChatListItem> =
    sortedWith(
        compareByDescending<ChatListItem> { it.isPinned }
            .thenByDescending { it.updatedAt }
    )

/**
 * The chat list follows the newest conversation when it changes. Updates to an
 * existing row (preview, timestamp) must not yank a reader who has scrolled
 * down back to the top.
 */
internal fun shouldScrollChatListToNewest(
    previousNewestChatId: String?,
    newestChatId: String?
): Boolean = newestChatId != null && newestChatId != previousNewestChatId

internal fun newestChatId(chats: List<ChatListItem>): String? =
    chats.maxByOrNull { it.updatedAt }?.id

/**
 * Lazy-column index of the newest chat, including pinned/recent headers, so a
 * new unpinned voice conversation is still reachable below a pinned section.
 */
internal fun newestChatScrollIndex(chats: List<ChatListItem>): Int? {
    val newest = chats.maxByOrNull { it.updatedAt } ?: return null
    val pinned = chats.filter { it.isPinned }
    val unpinned = chats.filterNot { it.isPinned }
    var index = 0
    if (pinned.isNotEmpty()) {
        if (newest.isPinned) {
            return 1 + pinned.indexOfFirst { it.id == newest.id }.coerceAtLeast(0)
        }
        index += 1 + pinned.size
    }
    if (unpinned.isNotEmpty()) {
        if (pinned.isNotEmpty()) index += 1
        index += unpinned.indexOfFirst { it.id == newest.id }.coerceAtLeast(0)
    }
    return index
}
