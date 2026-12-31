package com.ai.tinymodels.feature.chat.model

import androidx.compose.runtime.Immutable
import com.ai.tinymodels.domain.model.InferenceSettings
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.domain.model.WebSearchResult

/** A message rendered in the chat list. */
@Immutable
data class UiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    /** How much of an attached photo the model has read, before it starts to answer. */
    val photoPercent: Int? = null,
    val timestamp: Long = 0L,
    /** Wall-clock time when the assistant finished replying (null for user msgs / in-flight). */
    val completedAt: Long? = null,
    /** Estimated tokens for this message (null for in-flight placeholders). */
    val tokenCount: Int? = null,
    /** Absolute path of an attached photo (user messages, multimodal models). */
    val imagePath: String? = null,
    /** Web-search sources used to produce this assistant reply, if any. */
    val webSearchSources: List<WebSearchResult> = emptyList(),
    /** Model reasoning/thinking text, when available. */
    val thinking: String = "",
    /** Ordered answer/thinking segments for interleaved model output. */
    val segments: List<com.ai.tinymodels.core.inference.runtime.ChatSegment> = emptyList(),
    /** A saved partial is no longer live, but is not a finished answer either. */
    val isInterrupted: Boolean = false
)

/** State of the model chip shown in the top bar. */
sealed interface ModelChipState {
    data object NotSelected : ModelChipState
    data object Loading : ModelChipState
    data class Ready(
        val modelId: String,
        val backendLabel: String,
        /** The specific model file loaded (e.g. "model.int4.litertlm"), if known. */
        val fileName: String? = null
    ) : ModelChipState
    data class Error(val message: String) : ModelChipState
}

/** Generation lifecycle for the input bar (send vs stop). */
enum class GenerationState { IDLE, GENERATING }

/** Context-window usage shown to the user. */
@Immutable
data class ContextUsage(
    val usedTokens: Int = 0,
    val maxTokens: Int = 2048,
    val nearFull: Boolean = false
)

/** A row in the chat-history drawer. */
@Immutable
data class ChatListItem(
    val id: String,
    val title: String,
    val preview: String?,
    val updatedAt: Long,
    /** The model this chat was last used with (for the history row metadata). */
    val modelId: String? = null,
    /** Total number of messages in this chat. */
    val messageCount: Int = 0,
    /** Pinned chats are grouped at the top of the history list. */
    val isPinned: Boolean = false,
    val modelDisplayName: String? = null
)

/** Transient, user-facing error surfaced via snackbar/banner. */
@Immutable
data class ChatError(val message: String, val actionLabel: String? = null)

/** Model loading progress for the chat screen. */
@Immutable
data class ModelLoadProgress(
    val modelId: String,
    val progress: Float = 0f,
    val stage: LoadStage = LoadStage.INITIALIZING,
    /** Actual model file name when known; authoritative for display names. */
    val fileName: String? = null
) {
    enum class LoadStage {
        INITIALIZING,
        LOADING_WEIGHTS,
        READY
    }
}

/** A prompt on its way. It is shown before it is saved, because searching its files and making room can take seconds. */
@Immutable
data class SendingPrompt(val prompt: UiChatMessage, val reply: UiChatMessage, val documentIds: List<String>)

/** What was sent but could not be saved, on its way back to the message box. */
@Immutable
data class ReturnedDraft(val text: String, val imageUri: String?) {
    /** Text typed in the meantime stays behind it. */
    fun into(current: String): String = if (current.isBlank() || current == text) text else "$text\n$current"
}

/** The single, immutable UI state for the chat screen (MVI). */
@Immutable
data class ChatUiState(
    val chats: List<ChatListItem> = emptyList(),
    val activeChatId: String? = null,
    val messages: List<UiChatMessage> = emptyList(),
    val sending: SendingPrompt? = null,
    val returnedDraft: ReturnedDraft? = null,
    val model: ModelChipState = ModelChipState.NotSelected,
    val generation: GenerationState = GenerationState.IDLE,
    val serverControlsModel: Boolean = false,
    val serverCanEnqueue: Boolean = false,
    val serverModelFile: String? = null,
    val serverQueued: Boolean = false,
    /** ID of the assistant message currently being streamed, if any.
     *  Used by [observeMessages] to merge the optimistic placeholder with Room data. */
    val streamingMessageId: String? = null,
    val contextUsage: ContextUsage = ContextUsage(),
    val hasDownloadedModels: Boolean = true,
    val inferenceSettings: InferenceSettings = InferenceSettings(),
    val error: ChatError? = null,
    val modelLoadProgress: ModelLoadProgress? = null,
    /** Whether the inference-settings bottom sheet is open. */
    val showInferenceSettings: Boolean = false,
    /**
     * Digest of older turns that were summarized away to fit the model's
     * context window (context compaction). Non-null only when compaction
     * has occurred for the active chat; shown as a system chip in the list.
     */
    val compactedSummary: String? = null,
    /**
     * The model's TRUE compiled context window, detected from the model file
     * name (null when detection failed). Used as the automatic compaction
     * budget — NOT user-tunable anymore.
     */
    val detectedContextTokens: Int? = null,
    /** How many times compaction has run for the active chat (metric). */
    val compactionCount: Int = 0,
    /** True while a (manual or auto) compaction is running. */
    val isCompacting: Boolean = false,
    /** Result message of the last manual compaction (shown in the metrics sheet). */
    val compactionMessage: String? = null,
    /** Per-chat opt-in for the model's web_search tool (global setting gates availability). */
    val webSearchEnabled: Boolean = false,
    /** Global availability gate for the web_search tool (from app settings). */
    val webSearchAvailable: Boolean = true,
    /** Global "always search" setting (from app settings). */
    val webSearchAlways: Boolean = false,
    /** Tools and skills this chat sends to the model (web search keeps its own flag). */
    val toolSelection: com.ai.tinymodels.domain.model.ChatToolSelection =
        com.ai.tinymodels.domain.model.ChatToolSelection.NONE,
    /** Built-in and imported skills, for the tools screen and the + menu count. */
    val skillLibrary: List<com.ai.tinymodels.core.inference.skills.Skill> =
        com.ai.tinymodels.core.inference.skills.BuiltInSkills.all,
    /** Documents this chat answers from, oldest first. */
    val documents: List<com.ai.tinymodels.data.documents.LibraryDocument> = emptyList(),
    /** Everything in the library, to show files by their id. */
    val library: List<com.ai.tinymodels.data.documents.LibraryDocument> = emptyList(),
    /** Files that go with the next prompt. */
    val draftDocumentIds: List<String> = emptyList(),
    /** The files each prompt of this chat was sent with. */
    val messageDocumentIds: Map<String, List<String>> = emptyMap(),
    /** The sent prompt that is being changed, if any. */
    val promptEdit: PromptEdit? = null,
    /** A picked file is being read. Sending waits, or the answer would miss it. */
    val readingDocument: Boolean = false,
    /** The optional download that finds passages by meaning. */
    val documentSearchModel: com.ai.tinymodels.data.addons.AddOnState = com.ai.tinymodels.data.addons.AddOnState.Missing,
    /** Every reply comes in this language; empty follows the question. */
    val replyLanguage: String = "",
    val voiceTone: com.ai.tinymodels.domain.voice.VoiceTone = com.ai.tinymodels.domain.voice.VoiceTone.NATURAL,
    /** True when the loaded model has a vision encoder (photo attach allowed). */
    val isVisionModel: Boolean = false,
    /** Keep the screen awake while generating (from app settings). */
    val keepScreenOn: Boolean = true,
    /** Show per-message token estimates in Chat insights (from app settings). */
    val showTokenCounts: Boolean = false,
    /** App preference, before any open-room or standalone voice selection. */
    val defaultThinkingMode: ThinkingMode = ThinkingMode.ANSWER_ONLY,
    /** Effective generation request. Models need not support or honor this. */
    val thinkingMode: ThinkingMode = ThinkingMode.ANSWER_ONLY,
    /** Whether to render the model's reasoning when it is available. */
    val showThinking: Boolean = true,
    /** Which surface is presenting the conversation, independent of the loaded model. */
    val voiceSession: VoiceSession = VoiceSession.NONE,
    /** Microphone is actively listening for voice input. */
    val isListening: Boolean = false,
    /** Text-to-speech is currently speaking a reply. */
    val isSpeaking: Boolean = false,
    /** Last successful model call in this room, only shown while its reply is current. */
    val lastReplyStats: ReplyStats? = null,
    /** Latest attempt in this room, including stopped and unsuccessful turns. */
    val replyTimeline: ReplyTimeline? = null
) {
    /** The conversation with the prompt that is on its way. */
    val shownMessages: List<UiChatMessage>
        get() = sending?.let { (messages + it.prompt + it.reply).distinctBy(UiChatMessage::id) } ?: messages

    val draftDocuments get() = shown(draftDocumentIds - sending?.documentIds.orEmpty().toSet())
    val editDocuments get() = shown(promptEdit?.files?.documentIds.orEmpty())
    fun documentsOf(messageId: String) = shown(sending?.takeIf { it.prompt.id == messageId }?.documentIds ?: messageDocumentIds[messageId].orEmpty())
    private fun shown(ids: List<String>) = ids.mapNotNull { id -> library.firstOrNull { it.id == id } }

    val voiceModeActive: Boolean get() = voiceSession != VoiceSession.NONE

    /** The same guard drives both the visible action and handling a delayed tap. */
    fun canRegenerate(replyId: String): Boolean {
        val reply = messages.lastOrNull() ?: return false
        return canSend && !reply.isUser && !reply.isStreaming &&
            reply.id == replyId && messages.getOrNull(messages.lastIndex - 1)?.isUser == true
    }

    fun messagesAfter(promptId: String): List<String>? {
        val index = messages.indexOfFirst { it.id == promptId && it.isUser }
        return if (index < 0) null else messages.drop(index + 1).map { it.id }
    }

    val canSend: Boolean
        get() = isModelReady && generation == GenerationState.IDLE && !isCompacting && !readingDocument

    /**
     * Effective context window for display (gauge + metrics sheet). Prefers
     * the real per-model value (detected from the GGUF header / reported by
     * the loaded runtime) over [ContextUsage]'s UI default.
     */
    val maxContextTokens: Int
        get() = detectedContextTokens ?: contextUsage.maxTokens

    /** Shown on the + menu's Tools & skills entry. */
    val activeToolCount: Int
        get() = com.ai.tinymodels.feature.chat.tools.ChatToolsPresenter.activeCount(
            toolSelection, skillLibrary, com.ai.tinymodels.feature.chat.tools.ChatToolbox.CATALOG_NAMES
        )

    /**
     * True when a model is loaded, regardless of generation. The composer
     * stays editable while streaming so the next prompt can be typed; sending
     * still requires stopping the current generation first (see [canSend]).
     */
    val isModelReady: Boolean
        get() = if (serverControlsModel) serverCanEnqueue else model is ModelChipState.Ready
}

/** One-way events from the UI into the ViewModel (MVI intents). */
sealed interface ChatEvent {
    /** Selects a model — and optionally the exact file within it — to load. */
    data class SelectModel(val modelId: String, val fileName: String? = null) : ChatEvent
    data class SendMessage(val text: String, val imageUri: String? = null) : ChatEvent
    data object CancelGeneration : ChatEvent
    data class Regenerate(val replyId: String) : ChatEvent
    data class EditMessage(
        val messageId: String,
        val newText: String,
        /** Null = continue in a new chat. Otherwise remove only these exact messages. */
        val confirmedRemovalIds: List<String>? = null,
        /** Null keeps the files the prompt was sent with. */
        val files: PromptFiles? = null
    ) : ChatEvent
    data object NewChat : ChatEvent
    data class OpenChat(val chatId: String) : ChatEvent
    data class DeleteChat(val chatId: String) : ChatEvent
    data object DismissError : ChatEvent
    data class UpdateInferenceSettings(val settings: InferenceSettings) : ChatEvent
    data object OpenInferenceSettings : ChatEvent
    data object CloseInferenceSettings : ChatEvent
    /** Manually compact the conversation (from the context metrics sheet). */
    data object CompactConversation : ChatEvent
    /** Toggle the per-chat web_search tool (from the + menu in the input bar). */
    data class ToggleWebSearch(val enabled: Boolean) : ChatEvent
    /** Turn an on-device tool on or off for this chat (from the Tools & skills screen). */
    data class SetTool(val name: String, val enabled: Boolean) : ChatEvent
    /** Opens a sent prompt for changing. */
    data class StartEdit(val messageId: String) : ChatEvent
    data object CancelEdit : ChatEvent
    /** A picked photo for the prompt being changed, or null to take it out. */
    data class SetEditPhoto(val uri: String?) : ChatEvent
    /** Reads a picked file, to be sent with the next prompt or [toEdit] with the one being changed. */
    data class AddDocument(val uri: android.net.Uri, val toEdit: Boolean = false) : ChatEvent
    /** The same with a document from the library. */
    data class AttachDocument(val id: String, val toEdit: Boolean = false) : ChatEvent
    /** Takes a file out again before it is sent. */
    data class RemoveDraftDocument(val id: String, val fromEdit: Boolean = false) : ChatEvent
    /** Stops using a document here. It stays in the library. */
    data class DetachDocument(val id: String) : ChatEvent
    data object DownloadDocumentSearch : ChatEvent
    data class SetReplyLanguage(val tag: String) : ChatEvent
    /** Turn a skill on or off for this chat. */
    data class SetSkill(val id: String, val enabled: Boolean) : ChatEvent
    /** Toggle auto-speaking assistant replies. */
    /** Update microphone listening state (managed by UI speech recognizer). */
    data class SetListening(val listening: Boolean) : ChatEvent
    /** Update text-to-speech speaking state (managed by UI TTS). */
    data class SetSpeaking(val speaking: Boolean) : ChatEvent
    /** Room voice shares native state; standalone voice uses its own answer-only session. */
    data class SetVoiceMode(val active: Boolean, val sharedRoom: Boolean = false) : ChatEvent
}
