package com.ai.tinymodels.feature.chat

import com.ai.tinymodels.feature.server.AppServerController
import com.ai.tinymodels.feature.server.ServerDispatch
import com.ai.tinymodels.feature.server.ServerModel
import com.ai.tinymodels.feature.server.ServerModelTransition
import com.ai.tinymodels.feature.server.ServerModelUnavailable
import com.ai.tinymodels.feature.server.ServerQueueFull
import com.ai.tinymodels.feature.server.ServerState
import com.ai.tinymodels.feature.server.ServerTurnSource
import com.ai.tinymodels.feature.server.ownsRuntime
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import com.ai.tinymodels.data.documents.DocumentLibrary
import com.ai.tinymodels.domain.documents.DocumentPrompt
import com.ai.tinymodels.domain.documents.DocumentSource
import com.ai.tinymodels.domain.documents.Evidence
import com.ai.tinymodels.domain.documents.UnreadableDocument
import com.ai.tinymodels.domain.documents.isDocument
import com.ai.tinymodels.domain.voice.ReplyDirections
import com.ai.tinymodels.feature.documents.message
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.common.InferenceError
import com.ai.tinymodels.core.play.InAppReviewManager
import com.ai.tinymodels.R
import com.ai.tinymodels.core.inference.InferenceException
import com.ai.tinymodels.core.inference.ModelContextInspector
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.core.inference.ModelVisionSupport
import com.ai.tinymodels.core.inference.runtime.ChatSession
import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.core.inference.runtime.PromptDispatchObserver
import com.ai.tinymodels.core.inference.runtime.ChatTurn
import com.ai.tinymodels.core.inference.runtime.ContextBudgetExceededException
import com.ai.tinymodels.core.inference.runtime.SessionBudget
import com.ai.tinymodels.core.inference.runtime.SessionInputBudget
import com.ai.tinymodels.core.inference.runtime.SessionRequest
import com.ai.tinymodels.core.inference.tools.WebSearchToolSet
import com.ai.tinymodels.core.network.SearchBudget
import com.ai.tinymodels.core.network.SearchProgress
import com.ai.tinymodels.core.network.WebSearchPrompt
import com.ai.tinymodels.core.network.WebSearchQuery
import com.ai.tinymodels.domain.model.ChatMessage
import com.ai.tinymodels.domain.model.ChatToolSelection
import com.ai.tinymodels.domain.model.WebSearchResult
import com.ai.tinymodels.domain.model.InferenceSettings
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.domain.repository.WebSearchException
import com.ai.tinymodels.domain.repository.WebSearchRepository
import com.ai.tinymodels.feature.chat.model.ChatError
import com.ai.tinymodels.feature.chat.model.ChatEvent
import com.ai.tinymodels.feature.chat.model.ChatListItem
import com.ai.tinymodels.feature.chat.model.ChatMessageMapping
import com.ai.tinymodels.feature.chat.model.ChatThinkingPolicy
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.ModelLoadProgress
import com.ai.tinymodels.feature.chat.model.PromptEdit
import com.ai.tinymodels.feature.chat.model.PromptFiles
import com.ai.tinymodels.feature.chat.model.NewChatModelAction
import com.ai.tinymodels.feature.chat.model.ReplyActivityCodec
import com.ai.tinymodels.feature.chat.model.ReplyInputs
import com.ai.tinymodels.feature.chat.model.ReplyOutcome
import com.ai.tinymodels.feature.chat.model.ReplyTimeline
import com.ai.tinymodels.feature.chat.model.ReplyTimer
import com.ai.tinymodels.feature.chat.model.TimelineSearch
import com.ai.tinymodels.feature.chat.model.ReturnedDraft
import com.ai.tinymodels.feature.chat.model.SendingPrompt
import com.ai.tinymodels.feature.chat.model.UiChatMessage
import com.ai.tinymodels.feature.chat.model.VoiceSession
import com.ai.tinymodels.feature.chat.model.newChatModelAction
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

/**
 * MVI ViewModel for the chat feature. Exposes a single immutable [ChatUiState].
 *
 * Memory behavior is delegated to the process-wide [ModelManager]; this ViewModel
 * only orchestrates loading + per-chat [ChatSession]s (LiteRT-LM or GGUF,
 * chosen by the loaded file's format). The model survives configuration changes
 * because it is NOT owned here.
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val savedStateHandle: androidx.lifecycle.SavedStateHandle,
    private val modelManager: ModelManager,
    private val chatRepository: ChatRepository,
    private val modelRepository: ModelRepository,
    private val settingsRepository: SettingsRepository,
    webSearchRepository: WebSearchRepository,
    private val inAppReviewManager: InAppReviewManager,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val dispatchers: DispatcherProvider,
    private val toolbox: com.ai.tinymodels.feature.chat.tools.ChatToolbox,
    private val documents: DocumentLibrary
) : ViewModel() {

    // Unlike sampler settings, the reasoning override lasts only for this navigation
    // entry. Restore it across process recreation without changing the Room schema.
    private val _uiState = MutableStateFlow(
        ChatUiState(
            inferenceSettings = InferenceSettings(
                thinkingOverride = savedStateHandle.get<String>(ROOM_THINKING)?.let { name ->
                    ThinkingMode.entries.firstOrNull { it.name == name }
                }
            )
        )
    )
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val reviewRequestRelay = com.ai.tinymodels.core.play.ReviewRequestRelay()
    val reviewRequest: kotlinx.coroutines.flow.Flow<Unit> = reviewRequestRelay.requests

    fun requestInAppReview(activity: android.app.Activity) {
        viewModelScope.launch { inAppReviewManager.launchReview(activity) }
    }

    /** Downloaded models (parents) for the picker sheet. */
    val downloadedModels: StateFlow<List<DownloadedModel>> =
        modelRepository.observeDownloadedModels()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Downloaded model files (children) for the file-level picker sheet.
     * Vision projectors (`mmproj`) are companions, not models — they are
     * loaded automatically by their main model, so they are never pickable.
     */
    val downloadedFiles: StateFlow<List<DownloadedModelFile>> =
        modelRepository.observeDownloadedFiles()
            .map { files -> files.filterNot { it.fileName.isVisionProjectorFile() } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val timelineSearch = TimelineSearch(webSearchRepository, _uiState)
    private val webSearchToolSet = WebSearchToolSet(
        TimelineSearch(webSearchRepository, _uiState, requestedByModel = true)
    )
    private val timelineTools = com.ai.tinymodels.feature.chat.model.TimelineTools(_uiState)

    /** Everything the Tools & skills screen shows for this chat. */
    fun toolsScreenState(state: ChatUiState): com.ai.tinymodels.feature.chat.tools.ChatToolsScreenState =
        com.ai.tinymodels.feature.chat.tools.ChatToolsPresenter.present(
            selection = state.toolSelection,
            webSearchAvailable = state.webSearchAvailable,
            webSearchEnabled = state.webSearchEnabled,
            busy = state.generation != GenerationState.IDLE || state.isCompacting,
            library = state.skillLibrary,
            catalog = toolbox.catalog,
            webTools = webSearchToolSet.chatTools(),
            contextTokens = state.maxContextTokens,
        )
    private val searchProgress = SearchProgress()
    /** Non-null while an auto web search is running before generation. */
    val webSearchProgress: StateFlow<String?> = searchProgress.query

    // Metadata captured from the successfully constructed session, never
    // inferred later from mutable chat settings or downloaded model abilities.
    private var sessionInputs: ReplyInputs? = null
    private var session: ChatSession? = null
        set(value) {
            field = value
            sessionInputs = null
        }

    private var generationJob: Job? = null
    private var messagesJob: Job? = null
    private var activeModel: DownloadedModel? = null

    /**
     * Serializes ALL access to the native [ChatSession] / loaded model.
     * The native runtimes are NOT thread-safe: concurrent use of the same
     * conversation (e.g. a generation while compaction summarizes, or two
     * rebuilds racing) segfaults in liblitertlm_jni.so / the MediaPipe task.
     */
    private val nativeMutex = Mutex()

    /** FIFO across chat and shared Voice Mode. Never change a session halfway through a turn. */
    private val configurationMutex = Mutex()

    /** The modelId the current [session] was built against. Used to detect a
     *  stale session after the shared engine was swapped (e.g. by Benchmark). */
    private var sessionModelId: String? = null
    private var sessionBoundToServer = false

    private fun serverControlsModel(): Boolean =
        ServerDispatch.state.value != null || AppServerController.state.value.ownsRuntime

    /** Claim the exact resident file under this turn's permit, never a persisted chat preference. */
    private suspend fun bindServerModel(model: ServerModel) {
        val id = model.file.modelId
        val claim = modelManager.loadModel(
            modelId = id, modelFile = File(model.path), backend = _uiState.value.inferenceSettings.backend,
            cacheDir = appContext.cacheDir, chatOwner = chatRuntimeOwner,
        )
        if (claim !is com.ai.tinymodels.core.common.AppResult.Success) throw ServerModelUnavailable()
        configurationMutex.withLock {
            // Two variants with the same family ID can have different context, tools and vision.
            nativeMutex.withLock {
                session?.close()
                session = null
                sessionModelId = null
                activeFileName = model.file.fileName
                activeModel = null
                sessionBoundToServer = true
            }
        }
        _uiState.update { it.copy(
            model = ModelChipState.Ready(id, claim.data.backendUsed.name, model.file.fileName),
            isVisionModel = claim.data.visionEnabled, detectedContextTokens = claim.data.maxNumTokens,
            contextUsage = it.contextUsage.copy(usedTokens = 0, maxTokens = claim.data.maxNumTokens, nearFull = false)
        ) }
    }

    /** The specific file of the active model that was loaded, if known. */
    private var activeFileName: String? = null

    /**
     * Last search sources per chat (in-memory recall for follow-ups).
     * Without this, "what is the model name" after a searched answer is
     * asked of a model that can no longer see the search.
     */
    private val lastSearchSources = mutableMapOf<String, List<WebSearchResult>>()

    /**
     * Track loading progress. The native engine reports only discrete
     * milestones (10% → 30% → blocking call → 50% → 100%), and there is no
     * honest way to measure the blocking span — the dialog renders millstones
     * determinately and the blocking span indeterminately. Nothing here is
     * advanced artificially.
     */
    private fun onLoadProgress(modelId: String, progress: Float, stage: ModelLoadProgress.LoadStage) {
        _uiState.update {
            it.copy(
                modelLoadProgress = it.modelLoadProgress?.copy(
                    progress = progress.coerceIn(0f, 1f),
                    stage = stage
                )
            )
        }
    }

    /** The chatId for this screen, passed via nav arguments (SavedStateHandle). */
    val chatId: String? get() = savedStateHandle["chatId"]

    /** Preferred model to load, passed from Home or model details. */
    private val preferredModelId: String?
        get() = savedStateHandle["preferredModelId"]

    /** True when Home opened this screen through the "Web search" quick action. */
    private val startWithWebSearch: Boolean
        get() = savedStateHandle.get<Boolean>("webSearch") == true


    init {
        if (startWithWebSearch) {
            _uiState.update { it.copy(webSearchEnabled = true) }
        }
        observeChats()           // populate the history drawer
        observeDownloadedModels()
        observeEngineState()
        observeWebSearchAvailability()
        observeSkillLibrary()
        observeDocuments()

        val existingChatId = chatId?.takeIf { it != "new" }
        if (existingChatId != null) {
            // Opening a specific existing chat — load its model inside openChatInternal.
            viewModelScope.launch(Dispatchers.Default) { openChatInternal(existingChatId) }
        } else {
            viewModelScope.launch(Dispatchers.Default) { loadModelForNewChat() }
        }
    }

    private suspend fun loadModelForNewChat() {
        if (serverControlsModel()) return
        val preferred = preferredModelId?.takeIf { it.isNotBlank() }?.takeIf {
            modelRepository.getDownloadedModel(it) != null
        }
        val preferredFileName = savedStateHandle.get<String>("preferredFileName")
            ?.takeIf { it.isNotBlank() }
        val action = newChatModelAction(
            preferredModelId = preferred,
            loadedModelId = modelManager.loadedModelId,
            autoLoad = settingsRepository.getSettings().autoLoadLastModel,
            preferredFileName = preferredFileName
        )
        when (action) {
            NewChatModelAction.KEEP_CURRENT -> Unit
            NewChatModelAction.LOAD_PREFERRED -> preferred?.let { selectModel(it, preferredFileName) }
            NewChatModelAction.AUTO_LOAD -> {
                val model = settingsRepository.getLastUsedModelId()
                    ?.let { modelRepository.getDownloadedModel(it) }
                    ?: modelRepository.getLastDownloadedModel()
                model?.let { selectModel(it.modelId) }
            }
        }
    }

    fun onEvent(event: ChatEvent) {
        when (event) {
            is ChatEvent.SelectModel -> selectModel(event.modelId, event.fileName)
            is ChatEvent.SendMessage -> sendMessage(event.text, event.imageUri)
            ChatEvent.CancelGeneration -> cancelGeneration()
            is ChatEvent.Regenerate -> regenerate(event.replyId)
            is ChatEvent.EditMessage -> editMessage(event)
            ChatEvent.NewChat -> newChat()
            is ChatEvent.OpenChat -> openChat(event.chatId)
            is ChatEvent.DeleteChat -> deleteChat(event.chatId)
            ChatEvent.DismissError -> _uiState.update { it.copy(error = null) }
            is ChatEvent.UpdateInferenceSettings -> updateInferenceSettings(event.settings)
            ChatEvent.OpenInferenceSettings -> _uiState.update { it.copy(showInferenceSettings = true) }
            ChatEvent.CloseInferenceSettings -> _uiState.update { it.copy(showInferenceSettings = false) }
            ChatEvent.CompactConversation -> compactNow()
            is ChatEvent.ToggleWebSearch -> toggleWebSearch(event.enabled)
            is ChatEvent.SetTool -> changeToolSelection { it.withTool(event.name, event.enabled) }
            is ChatEvent.AddDocument -> addDocument(event.uri, event.toEdit)
            is ChatEvent.AttachDocument -> attachDocument(event.id, event.toEdit)
            is ChatEvent.RemoveDraftDocument -> changeFiles(event.fromEdit) { it - event.id }
            is ChatEvent.StartEdit -> startEdit(event.messageId)
            ChatEvent.CancelEdit -> _uiState.update { it.copy(promptEdit = null) }
            is ChatEvent.SetEditPhoto -> _uiState.update { state ->
                state.copy(promptEdit = state.promptEdit?.let { it.copy(files = it.files.copy(photo = event.uri)) })
            }
            is ChatEvent.DetachDocument -> detachDocument(event.id)
            ChatEvent.DownloadDocumentSearch -> viewModelScope.launch { documents.downloadSearchModel() }
            is ChatEvent.SetReplyLanguage -> viewModelScope.launch { settingsRepository.setReplyLanguage(event.tag) }
            is ChatEvent.SetSkill -> changeToolSelection { it.withSkill(event.id, event.enabled) }
            is ChatEvent.SetListening -> _uiState.update { it.copy(isListening = event.listening) }
            is ChatEvent.SetSpeaking -> _uiState.update { it.copy(isSpeaking = event.speaking) }
            is ChatEvent.SetVoiceMode -> setVoiceMode(event)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun observeDocuments() {
        viewModelScope.launch {
            documents.documents.collect { all -> _uiState.update { it.copy(library = all) } }
        }
        val chat = _uiState.map { it.activeChatId }.distinctUntilChanged()
        viewModelScope.launch {
            chat.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else documents.forChat(id) }
                .collect { used -> _uiState.update { it.copy(documents = used) } }
        }
        viewModelScope.launch {
            chat.flatMapLatest { id -> if (id == null) flowOf(emptyMap()) else documents.sentFiles(id) }
                .collect { sent -> _uiState.update { it.copy(messageDocumentIds = sent) } }
        }
        viewModelScope.launch {
            documents.searchModel.collect { model -> _uiState.update { it.copy(documentSearchModel = model) } }
        }
    }

    private fun addDocument(uri: android.net.Uri, toEdit: Boolean) {
        if (_uiState.value.readingDocument) return
        _uiState.update { it.copy(readingDocument = true, error = null) }
        viewModelScope.launch {
            val problem = try {
                attachDocument(documents.add(uri), toEdit)
                null
            } catch (failure: UnreadableDocument) {
                failure.problem
            } finally {
                _uiState.update { it.copy(readingDocument = false) }
            }
            if (problem != null) _uiState.update { it.copy(error = ChatError(appContext.getString(problem.message))) }
        }
    }

    private fun attachDocument(id: String, toEdit: Boolean) = changeFiles(toEdit) { (it + id).distinct() }

    /** Files wait in the message box or in the prompt being changed. They join the chat when it is sent. */
    private fun changeFiles(ofEdit: Boolean, change: (List<String>) -> List<String>) = _uiState.update { state ->
        if (!ofEdit) state.copy(draftDocumentIds = change(state.draftDocumentIds))
        else state.copy(promptEdit = state.promptEdit?.let { it.copy(files = it.files.copy(documentIds = change(it.files.documentIds))) })
    }

    private fun detachDocument(id: String) {
        val chatId = _uiState.value.activeChatId ?: return
        viewModelScope.launch { documents.detach(chatId, id) }
    }

    private fun filesOf(prompt: UiChatMessage) =
        PromptFiles(prompt.imagePath, _uiState.value.messageDocumentIds[prompt.id].orEmpty())

    private fun startEdit(messageId: String) {
        val state = _uiState.value
        val prompt = state.messages.firstOrNull { it.isUser && it.id == messageId } ?: return
        val later = state.messagesAfter(messageId) ?: return
        _uiState.update { it.copy(promptEdit = PromptEdit(messageId, prompt.text, filesOf(prompt), later)) }
    }

    private fun toggleWebSearch(enabled: Boolean) {
        val state = _uiState.value
        if (state.generation != GenerationState.IDLE || state.isCompacting ||
            !state.webSearchAvailable || state.webSearchEnabled == enabled
        ) return
        _uiState.update { it.copy(webSearchEnabled = enabled) }
        val chatId = state.activeChatId ?: return
        configureSession(chatId) { chatRepository.updateWebSearchEnabled(chatId, enabled) }
    }

    /** Same rules as [toggleWebSearch]: never mid-reply, and the session is rebuilt to match. */
    private fun changeToolSelection(change: (ChatToolSelection) -> ChatToolSelection) {
        val state = _uiState.value
        if (state.generation != GenerationState.IDLE || state.isCompacting) return
        val next = change(state.toolSelection)
        if (next == state.toolSelection) return
        _uiState.update { it.copy(toolSelection = next) }
        val chatId = state.activeChatId ?: return
        configureSession(chatId) { chatRepository.updateToolSelection(chatId, next) }
    }

    /**
     * Keep the library current. A deleted skill leaves the selection; an edited or
     * re-imported one rebuilds the session so the model sees the new instructions.
     */
    private fun observeSkillLibrary() {
        viewModelScope.launch {
            toolbox.skills.skills.collect { library ->
                val before = _uiState.value
                val selectedBefore = before.skillLibrary.filter { it.id in before.toolSelection.skills }
                val ids = library.map { it.id }.toSet()
                val kept = before.toolSelection.copy(skills = before.toolSelection.skills.filterTo(mutableSetOf()) { it in ids })
                _uiState.update { it.copy(skillLibrary = library) }
                if (kept != before.toolSelection) {
                    changeToolSelection { kept }
                } else if (library.filter { it.id in kept.skills } != selectedBefore) {
                    before.activeChatId?.let { configureSession(it) }
                }
            }
        }
    }

    /**
     * Enter the queue before returning to the caller, even on a rapid on/off/send.
     * A send waits for these writes before reading Room. A late settings change
     * must never replay a half-generated turn or close the model underneath it.
     */
    private fun configureSession(chatId: String, persist: suspend () -> Unit = {}) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            configurationMutex.withLock {
                withContext(dispatchers.default) {
                    try {
                        persist()
                        val current = _uiState.value
                        if (current.activeChatId != chatId || session == null) return@withContext
                        if (serverControlsModel() || current.generation != GenerationState.IDLE || current.isCompacting) {
                            // Rebuild from the committed transcript before the next call.
                            sessionModelId = null
                        } else {
                            rebuildSessionLocked(chatId, emptySet())
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        sessionModelId = null
                        _uiState.update { state ->
                            if (state.activeChatId != chatId) state
                            else state.copy(error = ChatError(friendlyConversationError(failure)))
                        }
                    }
                }
            }
        }
    }

    // ---- Observation ----

    private fun observeChats() {
        viewModelScope.launch(Dispatchers.Default) {
            chatRepository.observeChatSummaries().collect { summaries ->
                _uiState.update { state ->
                    state.copy(chats = summaries.map {
                        ChatListItem(
                            id = it.id,
                            title = it.title,
                            preview = it.lastMessagePreview,
                            updatedAt = it.updatedAt,
                            modelId = it.modelId,
                            messageCount = it.messageCount
                        )
                    })
                }
            }
        }
    }

    private fun observeDownloadedModels() {
        viewModelScope.launch(Dispatchers.Default) {
            modelRepository.observeDownloadedModels().collect { models ->
                _uiState.update { it.copy(hasDownloadedModels = models.isNotEmpty()) }
            }
        }
    }

    /** Global availability gate for the web_search tool (Settings switch). */
    private fun observeWebSearchAvailability() {
        viewModelScope.launch(Dispatchers.Default) {
            settingsRepository.settings.collect { settings ->
                var needsSessionRebuild = false
                _uiState.update {
                    val thinking = ChatThinkingPolicy.resolve(
                        it.thinkingMode, settings, it.voiceSession, it.inferenceSettings.thinkingOverride
                    )
                    val directionsBefore = it.replyDirections
                    val directionsAfter = ReplyDirections.system(settings.replyLanguage, settings.voice.tone, it.voiceModeActive)
                    needsSessionRebuild = thinking.rebuildSession || directionsBefore != directionsAfter ||
                        (it.webSearchEnabled && it.webSearchAvailable != settings.webSearchEnabled)
                    it.copy(
                        defaultThinkingMode = settings.thinkingMode,
                        webSearchAvailable = settings.webSearchEnabled,
                        webSearchAlways = settings.webSearchAlways,
                        replyLanguage = settings.replyLanguage,
                        voiceTone = settings.voice.tone,
                        keepScreenOn = settings.keepScreenOn,
                        showTokenCounts = settings.showTokenCounts,
                        thinkingMode = thinking.thinkingMode,
                        showThinking = thinking.showThinking
                    )
                }
                if (needsSessionRebuild) _uiState.value.activeChatId?.let { configureSession(it) }
            }
        }
    }

    private fun setVoiceMode(event: ChatEvent.SetVoiceMode) {
        val previous = _uiState.value.voiceSession
        val next = when {
            !event.active -> VoiceSession.NONE
            event.sharedRoom -> VoiceSession.SHARED_ROOM
            else -> VoiceSession.STANDALONE
        }
        if (previous == next) return
        // Shared Voice Mode is presentation-only. Standalone voice favors
        // direct answers even if the app default asks for reasoning.
        val before = _uiState.value
        _uiState.update { it.copy(voiceSession = next).withInference(it.inferenceSettings) }
        val current = _uiState.value
        if (before.thinkingMode != current.thinkingMode || before.replyDirections != current.replyDirections) current.activeChatId?.let { configureSession(it) }
    }

    /** The part of the instructions that depends on language, tone and whether the reply is spoken. */
    private val ChatUiState.replyDirections: String?
        get() = ReplyDirections.system(replyLanguage, voiceTone, voiceModeActive)

    private fun ChatUiState.withInference(settings: InferenceSettings) = copy(
        inferenceSettings = settings,
        thinkingMode = ChatThinkingPolicy.effectiveMode(defaultThinkingMode, settings.thinkingOverride, voiceSession)
    )

    private fun observeEngineState() {
        viewModelScope.launch(Dispatchers.Default) {
            combine(modelManager.engineState, ServerDispatch.state, AppServerController.state) { engine, route, lifecycle ->
                Triple(engine, route, lifecycle)
            }.collect { (engineState, route, lifecycle) ->
                val serverOwned = route != null || lifecycle.ownsRuntime
                val hostedFile = route?.model?.file
                val chip = when {
                    route?.transition is ServerModelTransition.Loading -> ModelChipState.Loading
                    route != null && hostedFile == null ->
                        ModelChipState.Error(appContext.getString(R.string.server_model_unavailable))
                    serverOwned && hostedFile == null -> ModelChipState.Loading
                    engineState is ModelManager.EngineState.Ready -> ModelChipState.Ready(
                        modelId = hostedFile?.modelId ?: engineState.model.modelId,
                        backendLabel = engineState.model.backendUsed.name,
                        fileName = hostedFile?.fileName ?: activeFileName
                    )
                    engineState is ModelManager.EngineState.Loading -> ModelChipState.Loading
                    engineState is ModelManager.EngineState.Error ->
                        ModelChipState.Error(friendlyError(engineState.error))
                    else -> ModelChipState.NotSelected
                }
                _uiState.update {
                    it.copy(
                        model = chip,
                        serverControlsModel = serverOwned,
                        // A started load can still be queued behind; a failed or cancelled load cannot.
                        serverCanEnqueue = route != null && (lifecycle is ServerState.Running || lifecycle == ServerState.Idle) &&
                            (hostedFile != null || route.transition is ServerModelTransition.Loading),
                        serverModelFile = hostedFile?.fileName,
                        isVisionModel = (engineState as? ModelManager.EngineState.Ready)
                            ?.model?.visionEnabled == true,
                        // The loaded model knows its real window (GGUF: n_ctx
                        // from file metadata). Sync it the moment the engine is
                        // ready so the context sheet is correct even before a
                        // ChatSession exists (new chats).
                        contextUsage = when (engineState) {
                            is ModelManager.EngineState.Ready ->
                                it.contextUsage.copy(maxTokens = engineState.model.maxNumTokens)
                            else -> it.contextUsage
                        }
                    )
                }
            }
        }
    }

    private val chatRuntimeOwner = Any()
    private var modelBeforeImageStudio: Pair<String, String?>? = null

    /** Release only this room's session before opening the separate native image runtime. */
    suspend fun prepareForImageStudio(): Boolean {
        val visible = _uiState.value
        // The room binds the server's model again for each turn, so there is nothing to release here.
        if (serverControlsModel()) return ServerDispatch.state.value != null && generationJob?.isActive != true
        if (generationJob?.isActive == true || visible.generation == GenerationState.GENERATING ||
            visible.isCompacting || visible.modelLoadProgress != null || !nativeMutex.tryLock()
        ) return false
        try {
            return modelManager.releaseChatForImages(chatRuntimeOwner) { releasedId, _ ->
                session?.close()
                session = null
                sessionModelId = null
                if (releasedId != null) modelBeforeImageStudio = releasedId to activeFileName
                documents.release(chatRuntimeOwner)
            }
        } finally {
            nativeMutex.unlock()
        }
    }

    fun resumeAfterImageStudio() {
        val (modelId, fileName) = modelBeforeImageStudio ?: return
        modelBeforeImageStudio = null
        selectModel(modelId, fileName)
    }

    // ---- Model selection / loading ----

    private fun selectModel(modelId: String, fileName: String? = null) {
        if (serverControlsModel()) return
        // Same model AND same file already loaded with a live session — nothing to do.
        if (modelManager.loadedModelId == modelId && session != null && activeFileName == fileName) return
        viewModelScope.launch(Dispatchers.Default) {
            val downloaded = modelRepository.getDownloadedModel(modelId)
            if (downloaded == null) {
                _uiState.update { it.copy(error = ChatError(appContext.getString(R.string.chat_error_model_not_downloaded, modelId))) }
                return@launch
            }
            // Resolve the exact file record to load — the user's pick, or the
            // first downloaded file as fallback.
            val fileRecord = if (fileName != null) {
                modelRepository.getModelFile(downloaded.modelId, fileName)
            } else {
                modelRepository.getDownloadedFileForModel(downloaded.modelId)
            }
            if (fileRecord == null) {
                _uiState.update {
                    it.copy(error = ChatError(
                        appContext.getString(R.string.chat_error_model_file_missing),
                        appContext.getString(R.string.chat_error_re_download)
                    ))
                }
                return@launch
            }
            // A vision projector shares the .gguf extension but is not a
            // language model. Loading it natively always fails — explain why
            // instead of surfacing the raw loader error.
            if (fileRecord.fileName.isVisionProjectorFile()) {
                _uiState.update {
                    it.copy(
                        error = ChatError(
                            appContext.getString(R.string.downloaded_file_projector_error)
                        )
                    )
                }
                return@launch
            }
            val modelFile = File(File(downloaded.localPath), fileRecord.fileName.substringAfterLast("/"))
            if (!modelFile.exists()) {
                _uiState.update {
                    it.copy(error = ChatError(
                        appContext.getString(R.string.chat_error_model_file_missing),
                        appContext.getString(R.string.chat_error_re_download)
                    ))
                }
                return@launch
            }
            val chatId = _uiState.value.activeChatId
            val chat = chatId?.let { chatRepository.getChat(it) }
            val inference = chat?.inferenceSettings ?: _uiState.value.inferenceSettings

            // Publish the loading state BEFORE touching the model file. GGUF
            // context detection parses the file header (and used to read the
            // whole tokenizer), which delayed this dialog by seconds while the
            // room sat on its "Pick a model" empty state.
            _uiState.update {
                it.copy(
                    modelLoadProgress = ModelLoadProgress(
                        modelId = modelId,
                        progress = 0f,
                        stage = ModelLoadProgress.LoadStage.INITIALIZING,
                        fileName = fileRecord.fileName
                    )
                )
            }
            // Detect the model's true compiled context window — the automatic
            // compaction budget. Context is NO LONGER user-tunable: detected
            // value when available, safe default otherwise.
            // File I/O — must stay off the main thread (ANR otherwise).
            val detectedContext = withContext(dispatchers.io) {
                ModelContextInspector.detectContext(modelFile)
            }
            val effectiveMaxTokens = detectedContext
                ?: com.ai.tinymodels.domain.model.InferenceSettings.DEFAULT_CONTEXT_TOKENS

            // Surface the detected context window to the UI — the top-bar ring
            // AND the context-usage sheet both read this value.
            _uiState.update {
                it.copy(
                    detectedContextTokens = detectedContext,
                    contextUsage = it.contextUsage.copy(
                        maxTokens = detectedContext ?: it.contextUsage.maxTokens
                    )
                )
            }
            
            // Track loading progress for the loading dialog.
            _uiState.update {
                it.copy(
                    modelLoadProgress = ModelLoadProgress(
                        modelId = modelId,
                        progress = 0f,
                        stage = ModelLoadProgress.LoadStage.INITIALIZING,
                        fileName = fileRecord.fileName
                    )
                )
            }

            // Record the file being loaded BEFORE the engine flips to Ready so the
            // chip collector (observeEngineState) already sees the correct value.
            // Use the resolved record's name so auto-loads (no explicit pick)
            // also highlight the right file in the picker sheet.
            activeFileName = fileRecord.fileName

            // Track loading progress for the loading dialog.
            _uiState.update {
                it.copy(
                    modelLoadProgress = ModelLoadProgress(
                        modelId = modelId,
                        progress = 0f,
                        stage = ModelLoadProgress.LoadStage.INITIALIZING,
                        fileName = fileRecord.fileName
                    )
                )
            }

            // The native engine reports only a few discrete milestones (10% → 30% → 50%)
            // around one long-blocking initialize() call. They are passed through
            // untouched — the dialog animates to them naturally and renders the
            // unmeasurable blocking span indeterminately. Nothing moves that the
            // engine did not move.
            if (serverControlsModel()) {
                _uiState.update { it.copy(modelLoadProgress = null) }
                return@launch
            }
            val result = modelManager.loadModel(
                modelId = modelId,
                modelFile = modelFile,
                backend = inference.backend,
                maxNumTokens = effectiveMaxTokens,
                chatOwner = chatRuntimeOwner,
                onProgress = { progress, stage ->
                    val uiStage = when (stage) {
                        ModelManager.ModelLoadStage.INITIALIZING -> ModelLoadProgress.LoadStage.INITIALIZING
                        ModelManager.ModelLoadStage.LOADING_WEIGHTS -> ModelLoadProgress.LoadStage.LOADING_WEIGHTS
                        ModelManager.ModelLoadStage.READY -> ModelLoadProgress.LoadStage.READY
                    }
                    onLoadProgress(modelId, progress, uiStage)
                }
            )
            when (result) {
                is com.ai.tinymodels.core.common.AppResult.Success -> {
                    sessionBoundToServer = false
                    activeModel = downloaded
                    // The runtime reports the context window it ACTUALLY loaded
                    // with (GGUF: n_ctx from metadata) — authoritative for both
                    // the gauge and the sheet.
                    val loadedMaxTokens = result.data.maxNumTokens
                    // Animate to 100% with "Ready!" label, hold briefly, then dismiss.
                    _uiState.update {
                        it.copy(
                            modelLoadProgress = it.modelLoadProgress?.copy(
                                progress = 1.0f,
                                stage = ModelLoadProgress.LoadStage.READY
                            ),
                            detectedContextTokens = loadedMaxTokens,
                            contextUsage = it.contextUsage.copy(maxTokens = loadedMaxTokens)
                        )
                    }
                    delay(400)
                    _uiState.update { it.copy(modelLoadProgress = null) }
                    if (serverControlsModel()) return@launch
                    // Persist last-used model preference.
                    settingsRepository.setLastUsedModelId(modelId)
                    // (Re)build a conversation bound to the active chat, if any.
                    _uiState.value.activeChatId?.let { rebuildSession(it) }
                }
                is com.ai.tinymodels.core.common.AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            error = ChatError(result.error.message ?: appContext.getString(R.string.chat_error_failed_to_load)),
                            modelLoadProgress = null
                        )
                    }
                }
            }
        }
    }

    private companion object {

        /** Compaction triggers when usage crosses this fraction of the budget. */
        const val COMPACTION_HEADROOM = 0.90
        const val ROOM_THINKING = "roomThinking"

        // Same tag as WebSearchToolSet's tool logs so one logcat filter
        // (adb logcat -s TinyModelsJourney) shows the entire turn.
        private const val TAG = "TinyModelsJourney"
    }

    // ---- Chat lifecycle ----

    private fun newChat() {
        // Do NOT write to the DB here. Just reset the active chat state so the
        // user sees a blank canvas. The actual DB row is created in sendMessage()
        // when the user actually sends their first message.
        TinyLog.i(TAG, "JOURNEY: newChat — closing session and resetting active chat state")
        savedStateHandle["chatId"] = "new"
        savedStateHandle.remove<String>(ROOM_THINKING)
        session?.close()
        session = null
        _uiState.update {
            it.withInference(InferenceSettings()).copy(
                activeChatId = null,
                draftDocumentIds = emptyList(),
                messageDocumentIds = emptyMap(),
                promptEdit = null,
                replyTimeline = null,
                lastReplyStats = null,
                messages = emptyList(),
                sending = null,
                returnedDraft = null,
                streamingMessageId = null,
                generation = GenerationState.IDLE,
                error = null,
                compactedSummary = null,
                compactionCount = 0,
                webSearchEnabled = false,
                toolSelection = ChatToolSelection.NONE
            )
        }
    }

    private fun openChat(chatId: String) {
        viewModelScope.launch(Dispatchers.Default) { openChatInternal(chatId) }
    }

    private suspend fun openChatInternal(chatId: String) {
        val chat = chatRepository.getChat(chatId) ?: return
        val restored = ReplyActivityCodec.decode(chatRepository.getReplyActivity(chatId))
        TinyLog.i(
            TAG,
            "JOURNEY: openChat(chatId=$chatId, model=${chat.modelId}, " +
                "webSearchEnabled=${chat.webSearchEnabled}, compactionCount=${chat.compactionCount})"
        )
        // Surface settings + start observing the conversation BEFORE any model
        // work. Session creation waits on ModelManager's load mutex, so
        // anything ordered after rebuildSession only appears once the engine
        // has fully loaded — that ordering made history chats sit frozen for
        // the entire load (screen blank, "3 seconds"+) before messages showed.
        withContext(Dispatchers.Main.immediate) {
            val sameEntry = this@ChatViewModel.chatId == chatId
            if (!sameEntry) savedStateHandle.remove<String>(ROOM_THINKING)
            savedStateHandle["chatId"] = chatId
            _uiState.update {
                val settings = chat.inferenceSettings.copy(
                    thinkingOverride = if (sameEntry) it.inferenceSettings.thinkingOverride else null
                )
                it.withInference(settings).copy(
                    activeChatId = chatId,
                    replyTimeline = if (it.activeChatId == chatId) it.replyTimeline ?: restored else restored,
                    lastReplyStats = if (it.activeChatId == chatId) it.lastReplyStats else null,
                    compactedSummary = chat.compactedSummary,
                    compactionCount = chat.compactionCount,
                    webSearchEnabled = chat.webSearchEnabled,
                    toolSelection = chat.toolSelection
                )
            }
        }
        observeMessages(chatId)
        if (serverControlsModel()) return // bind lazily at dispatch; never switch for a room
        if (modelManager.loadedModelId != chat.modelId) {
            // selectModel triggers rebuildSession via activeChatId when ready.
            selectModel(chat.modelId)
        } else {
            rebuildSession(chatId)
        }
    }

    private fun deleteChat(chatId: String) {
        viewModelScope.launch(Dispatchers.Default) {
            TinyLog.i(TAG, "JOURNEY: deleteChat(chatId=$chatId)")
            chatRepository.deleteChat(chatId)
            if (_uiState.value.activeChatId == chatId) {
                withContext(Dispatchers.Main.immediate) {
                    if (_uiState.value.activeChatId == chatId) newChat()
                }
            }
        }
    }

    /** Build a fresh [ChatSession] restoring prior turns for [chatId]. */
    private suspend fun rebuildSession(
        chatId: String,
        excludeMessageIds: Set<String> = emptySet(),
        pendingInputTokens: Int = 0
    ) {
        configurationMutex.withLock {
            if (_uiState.value.activeChatId == chatId) {
                rebuildSessionLocked(chatId, excludeMessageIds, pendingInputTokens)
            }
        }
    }

    private suspend fun rebuildSessionLocked(
        chatId: String,
        excludeMessageIds: Set<String>,
        pendingInputTokens: Int = 0
    ) {
        // Close under the same lock that guards generation and compaction:
        // closing a native conversation while it is still decoding is the
        // use-after-free crash, not a catchable exception. Taking the lock
        // makes a rebuild requested mid-generation land after that turn, never
        // underneath it.
        withContext(dispatchers.io) {
            nativeMutex.withLock {
                session?.close()
                session = null
            }
        }
        val chat = chatRepository.getChat(chatId)
        val inference = chat?.inferenceSettings ?: InferenceSettings()
        // Messages covered by a compaction digest are excluded — their gist
        // is carried by the digest instead (folded into the system prompt).
        val cutoff = chat?.compactedUpToCreatedAt
        val history = chatRepository.getMessages(chatId)
            .filter {
                it.isComplete &&
                    !SessionBudget.isCoveredByDigest(it.createdAt, cutoff) &&
                    it.id !in excludeMessageIds
            }
            .map {
                ChatTurn(
                    role = if (it.role == ChatMessage.Role.USER) ChatTurn.Role.USER else ChatTurn.Role.ASSISTANT,
                    text = it.content,
                    imagePaths = listOfNotNull(it.imagePath)
                )
            }
        // Tools: only what this chat turned on is sent — an ordinary chat carries
        // zero tool overhead. LiteRT-LM binds the tools natively; GGUF describes
        // them in the prompt. Web search also needs the global availability gate.
        val toolsSupported = modelManager.activeRuntimeSupportsTools
        val webSearchOn = toolsSupported && _uiState.value.webSearchAvailable && chat?.webSearchEnabled == true
        val capabilities = com.ai.tinymodels.feature.chat.tools.ChatCapabilities.assemble(
            selection = chat?.toolSelection ?: ChatToolSelection.NONE,
            webSearch = webSearchOn,
            webTools = webSearchToolSet.chatTools(),
            catalog = toolbox.catalog,
            library = toolbox.skills.skills.first(),
        )
        val tools = if (toolsSupported) capabilities.tools.map(timelineTools::wrap) else emptyList()
        TinyLog.i(
            TAG,
            "Tools for chat $chatId: ${tools.joinToString { it.spec.name }.ifEmpty { "none" }}; " +
                "skills: ${capabilities.skills.joinToString { it.id }.ifEmpty { "none" }} " +
                "(runtime=$toolsSupported, webGlobal=${_uiState.value.webSearchAvailable}, webChat=${chat?.webSearchEnabled})"
        )
        val priorSummary = chat?.compactedSummary
        val configuredInputs = ReplyInputs(
            skills = capabilities.skills.map { it.name },
            availableTools = tools.map { it.spec.name },
            hasSummary = !priorSummary.isNullOrBlank(),
            hasCustomInstructions = inference.systemInstruction.isNotBlank() &&
                inference.systemInstruction != InferenceSettings().systemInstruction
        )
        // When search is on, tell the model it can read live results so it
        // never says "I cannot access the internet" over fresh headlines.
        val directions = _uiState.value.replyDirections
        val effectiveSystem = if (webSearchOn || capabilities.systemAddition != null || directions != null) {
            listOfNotNull(
                inference.systemInstruction?.takeIf { it.isNotBlank() },
                WebSearchPrompt.SYSTEM_LINE.takeIf { webSearchOn },
                capabilities.systemAddition,
                directions
            ).joinToString("\n\n")
        } else {
            inference.systemInstruction
        }
        TinyLog.i(
            TAG,
            "JOURNEY: rebuildSession(chat=$chatId) — " +
                "systemInstructionChars=${effectiveSystem?.length ?: 0}, " +
                "history=${history.size} turns (cutoff=${cutoff ?: "none"}), " +
                "priorSummary=${priorSummary?.let { "${it.length} chars" } ?: "none"}, " +
                "tools=${tools.size}"
        )

        // Session construction is native blocking work — run it off the main
        // thread (viewModelScope defaults to Dispatchers.Main). Hold the native
        // mutex: closing the old session + creating the new one must never race
        // another native call.
        //
        // Vision guard: a runtime without a vision path (text-only .litertlm or
        // any MediaPipe model) cannot hold ImageFile parts — restoring a
        // photo-carrying chat onto it fails native session creation. Strip
        // attachments to their text so the chat stays usable; photo sends are
        // blocked up-front in sendMessage().
        val visionEnabled = modelManager.isVisionModelLoaded
        val hadImages = ModelVisionSupport.historyHasImages(history)
        if (hadImages && !visionEnabled) {
            TinyLog.i(
                TAG,
                "JOURNEY: rebuildSession(chat=$chatId) — text-only model, " +
                    "stripping photo attachments from ${history.count { it.imagePaths.isNotEmpty() }} turn(s)"
            )
        }
        val effectiveHistory =
            if (visionEnabled) history else ModelVisionSupport.stripImages(history)
        try {
            withContext(dispatchers.io) {
                nativeMutex.withLock {
                    session = modelManager.createSession(
                        SessionRequest(
                            maxContextTokens = modelManager.activeMaxNumTokens
                                ?: ModelManager.DEFAULT_MAX_TOKENS,
                            systemInstruction = effectiveSystem,
                            history = effectiveHistory,
                            sampler = com.ai.tinymodels.domain.model.SamplerSettings(
                                temperature = inference.temperature,
                                topK = inference.topK,
                                topP = inference.topP
                            ),
                            priorSummary = chat?.compactedSummary,
                            modelName = if (sessionBoundToServer) modelManager.loadedModelId else chat?.modelId,
                            tools = tools,
                            thinkingMode = _uiState.value.thinkingMode,
                            pendingInputTokens = pendingInputTokens
                        ),
                        owner = chatRuntimeOwner
                    )
                    sessionInputs = configuredInputs
                }
            }
            sessionModelId = modelManager.loadedModelId
            updateContextUsage()
            if (hadImages && !visionEnabled) {
                _uiState.update { it.copy(error = ChatError(appContext.getString(ModelVisionSupport.visionUnsupportedMessageRes()))) }
            }
        } catch (e: InferenceException) {
            // Engine not loaded yet; session will be built when the model finishes loading.
        } catch (e: CancellationException) {
            throw e
        } catch (throwable: Throwable) {
            // Native conversation creation failed — this MUST NOT crash the
            // app (previously a FATAL EXCEPTION for
            // "TF_LITE_VISION_ENCODER not found in the model" when a
            // photo-carrying chat was restored onto a text-only model).
            TinyLog.e(TAG, "JOURNEY: rebuildSession failed: ${throwable.message}", throwable)
            if (!serverControlsModel() && ModelVisionSupport.isVisionEncoderError(throwable)) {
                handleVisionEncoderFailure(history, effectiveSystem, inference, tools, chat, pendingInputTokens, configuredInputs)
            } else {
                session = null
                _uiState.update { it.copy(error = ChatError(friendlyConversationError(throwable))) }
            }
        }
    }

    /**
     * Self-healing path for `TF_LITE_VISION_ENCODER not found`: the live
     * engine was built with vision against a text-only model. Reload the
     * engine without vision, then rebuild the session with photo attachments
     * stripped. Falls back to a user-facing error when the reload fails.
     */
    private suspend fun handleVisionEncoderFailure(
        history: List<ChatTurn>,
        effectiveSystem: String?,
        inference: InferenceSettings,
        tools: List<com.ai.tinymodels.core.inference.tools.ChatTool>,
        chat: com.ai.tinymodels.domain.model.Chat?,
        pendingInputTokens: Int,
        configuredInputs: ReplyInputs
    ) {
        val stripped = ModelVisionSupport.stripImages(history)
        val reloaded = try {
            withContext(dispatchers.io) { modelManager.reloadWithoutVision() }
        } catch (throwable: Throwable) {
            TinyLog.w(TAG, "Vision self-heal reload failed: ${throwable.message}")
            false
        }
        if (reloaded) {
            try {
                withContext(dispatchers.io) {
                    nativeMutex.withLock {
                        session = modelManager.createSession(
                            SessionRequest(
                                maxContextTokens = modelManager.activeMaxNumTokens
                                    ?: ModelManager.DEFAULT_MAX_TOKENS,
                                systemInstruction = effectiveSystem,
                                history = stripped,
                                sampler = com.ai.tinymodels.domain.model.SamplerSettings(
                                    temperature = inference.temperature,
                                    topK = inference.topK,
                                    topP = inference.topP
                                ),
                                priorSummary = chat?.compactedSummary,
                                modelName = if (sessionBoundToServer) modelManager.loadedModelId else chat?.modelId,
                                tools = tools,
                                thinkingMode = _uiState.value.thinkingMode,
                                pendingInputTokens = pendingInputTokens
                            ),
                            owner = chatRuntimeOwner
                        )
                        sessionInputs = configuredInputs
                    }
                }
                sessionModelId = modelManager.loadedModelId
                updateContextUsage()
                _uiState.update { it.copy(error = ChatError(appContext.getString(ModelVisionSupport.visionUnsupportedMessageRes()))) }
                return
            } catch (retryFailure: Throwable) {
                TinyLog.e(TAG, "Rebuild after vision reload failed: ${retryFailure.message}", retryFailure)
            }
        } else if (ModelVisionSupport.historyHasImages(history)) {
            // Engine already vision-free but the history still carried photos
            // (e.g. loaded before this fix): one retry with stripped history.
            try {
                withContext(dispatchers.io) {
                    nativeMutex.withLock {
                        session = modelManager.createSession(
                            SessionRequest(
                                maxContextTokens = modelManager.activeMaxNumTokens
                                    ?: ModelManager.DEFAULT_MAX_TOKENS,
                                systemInstruction = effectiveSystem,
                                history = stripped,
                                sampler = com.ai.tinymodels.domain.model.SamplerSettings(
                                    temperature = inference.temperature,
                                    topK = inference.topK,
                                    topP = inference.topP
                                ),
                                priorSummary = chat?.compactedSummary,
                                modelName = if (sessionBoundToServer) modelManager.loadedModelId else chat?.modelId,
                                tools = tools,
                                thinkingMode = _uiState.value.thinkingMode,
                                pendingInputTokens = pendingInputTokens
                            ),
                            owner = chatRuntimeOwner
                        )
                        sessionInputs = configuredInputs
                    }
                }
                sessionModelId = modelManager.loadedModelId
                updateContextUsage()
                _uiState.update { it.copy(error = ChatError(appContext.getString(ModelVisionSupport.visionUnsupportedMessageRes()))) }
                return
            } catch (retryFailure: Throwable) {
                TinyLog.e(TAG, "Stripped-history rebuild failed: ${retryFailure.message}", retryFailure)
            }
        }
        session = null
        _uiState.update { it.copy(error = ChatError(appContext.getString(ModelVisionSupport.visionUnsupportedMessageRes()))) }
    }

    /**
     * Compact the conversation when it outgrows the model's context budget:
     * summarize older turns into a digest (via the same local model), persist
     * it with a cutoff timestamp, and rebuild the session so the KV cache
     * only holds the digest + recent turns. Falls back to the plain
     * sliding-window trim if summarization fails.
     */
    private suspend fun maybeCompact(chatId: String) {
        val activeSession = session ?: return
        val chat = chatRepository.getChat(chatId) ?: return
        // The summarization generation is native blocking work — run the
        // whole compaction flow off the main thread. It owns the configuration
        // lock and acquires the native lock only while using the runtime.
        withContext(dispatchers.io) { maybeCompactInternal(chatId, activeSession, chat) }
    }

    /**
     * Manual compaction (context metrics sheet's Compact button). Same flow
     * as auto-compaction but bypasses the 90% threshold check.
     */
    private fun compactNow() {
        if (serverControlsModel()) {
            _uiState.update { it.copy(compactionMessage = appContext.getString(R.string.chat_server_compaction)) }
            return
        }
        if (!_uiState.value.canSend || configurationMutex.isLocked) return
        val chatId = _uiState.value.activeChatId ?: return
        val activeSession = session ?: return
        TinyLog.i(TAG, "JOURNEY: manual compaction requested for chat $chatId")
        _uiState.update { it.copy(isCompacting = true, compactionMessage = null) }
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val chat = chatRepository.getChat(chatId)
                val message = if (chat == null) {
                    appContext.getString(R.string.chat_compaction_no_active_chat)
                } else {
                    withContext(dispatchers.io) { compactInternal(chatId, activeSession, chat) }
                }
                updateContextUsage()
                _uiState.update { it.copy(compactionMessage = message) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                TinyLog.w(TAG, "Could not compact chat", failure)
                _uiState.update { it.copy(compactionMessage = appContext.getString(R.string.chat_error_summarization_failed)) }
            } finally {
                _uiState.update { it.copy(isCompacting = false) }
            }
        }
    }

    /** The automatic compaction budget: loaded/detected context window, or safe default. */
    private fun autoContextBudget(): Int =
        modelManager.activeMaxNumTokens
            ?: _uiState.value.detectedContextTokens
            ?: com.ai.tinymodels.domain.model.InferenceSettings.DEFAULT_CONTEXT_TOKENS

    private suspend fun maybeCompactInternal(
        chatId: String,
        activeSession: ChatSession,
        chat: com.ai.tinymodels.domain.model.Chat
    ) {
        // Trigger at 90% of the budget — NOT 10%: (1 - HEADROOM) was an
        // inversion that compacted after ~1 short turn.
        val budget = (autoContextBudget() * COMPACTION_HEADROOM).toInt()
        if (activeSession.estimatedTokensInContext < budget) {
            TinyLog.i(
                TAG,
                "JOURNEY: auto-compaction skipped — " +
                    "${activeSession.estimatedTokensInContext} tokens < trigger $budget"
            )
            return
        }
        TinyLog.i(
            TAG,
            "JOURNEY: auto-compaction triggered — " +
                "${activeSession.estimatedTokensInContext} tokens >= trigger $budget"
        )
        _uiState.update { it.copy(isCompacting = true) }
        try {
            compactInternal(chatId, activeSession, chat)
        } finally {
            _uiState.update { it.copy(isCompacting = false) }
        }
    }

    /**
     * The actual compaction work. Configuration is locked through the rebuild;
     * native work never waits for configuration while holding the native mutex.
     * Returns a user-facing result message for the metrics sheet.
     */
    private suspend fun compactInternal(
        chatId: String,
        activeSession: ChatSession,
        chat: com.ai.tinymodels.domain.model.Chat,
        excludeMessageIds: Set<String> = emptySet(),
        pendingInputTokens: Int = 0
    ): String = configurationMutex.withLock {
        if (session !== activeSession || _uiState.value.activeChatId != chatId) {
            return@withLock appContext.getString(R.string.chat_compaction_no_active_chat)
        }
        val budget = autoContextBudget()

        // Only live (not yet summarized) turns are eligible. Re-summarizing
        // the already-compacted prefix would bloat the digest and overstate
        // the reported savings.
        val allLive = chatRepository.getMessages(chatId)
            .filter {
                it.isComplete &&
                    !SessionBudget.isCoveredByDigest(it.createdAt, chat.compactedUpToCreatedAt)
            }
        // The unsent prompt (and an old reply being retried) must never be
        // summarized or swallowed by a timestamp cutoff.
        val live = allLive.takeWhile { it.id !in excludeMessageIds }
        val allTurns = live.map {
            ChatTurn(
                role = if (it.role == ChatMessage.Role.USER) ChatTurn.Role.USER else ChatTurn.Role.ASSISTANT,
                text = it.content,
                imagePaths = listOfNotNull(it.imagePath)
            )
        }
        // Keep the most recent turns that fit in half the budget; summarize the rest.
        val keepBudget = budget / 2
        val kept = SessionBudget.trimToBudget(allTurns, keepBudget)
        val olderCount = SessionBudget.compactionPrefixSize(
            allLive.map { it.createdAt }, allTurns.size - kept.size
        )
        if (olderCount <= 0) {
            return@withLock appContext.getString(R.string.chat_error_nothing_to_compact)
        }
        val olderEntities = live.take(olderCount)
        val older = olderEntities.map {
            ChatTurn(
                role = if (it.role == ChatMessage.Role.USER) ChatTurn.Role.USER else ChatTurn.Role.ASSISTANT,
                text = it.content,
                imagePaths = listOfNotNull(it.imagePath)
            )
        }

        // Include the previous digest in the summarization input (iterative
        // compaction: summarize the summary).
        val priorDigest = chat.compactedSummary
        val digestInput = if (priorDigest != null) {
            listOf(ChatTurn(ChatTurn.Role.ASSISTANT, priorDigest)) + older
        } else {
            older
        }
        val digest = nativeMutex.withLock {
            // LiteRT closes the previous native conversation before opening a
            // clean summarization session. A cancellation must invalidate it.
            val expectedModelId = sessionModelId
            sessionModelId = null
            SessionBudget.acceptDigest(
                expectedModelId?.let { modelManager.summarizeChatSession(it, activeSession, digestInput) },
                SessionBudget.digestTokenBudget(budget),
            )
        }
        if (digest == null) {
            rebuildSessionLocked(chatId, excludeMessageIds, pendingInputTokens)
            return@withLock appContext.getString(R.string.chat_error_summarization_failed)
        }
        // Cutoff by entity identity, never by content match: duplicate texts
        // ("thanks", "hi") previously resolved the cutoff to the wrong message
        // and silently dropped live turns from context. Contract: messages at
        // or before the cutoff are covered by the digest (see isCoveredByDigest).
        val newCutoff = olderEntities.last().createdAt
        chatRepository.saveCompaction(chatId, digest, newCutoff)
        _uiState.update {
            it.copy(
                compactedSummary = digest,
                compactionCount = chat.compactionCount + 1
            )
        }
        rebuildSessionLocked(chatId, excludeMessageIds, pendingInputTokens)
        appContext.resources.getQuantityString(
            R.plurals.chat_error_compacted_messages,
            older.size,
            older.size
        )
    }

    private fun observeMessages(chatId: String) {
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch(Dispatchers.Default) {
            chatRepository.observeMessages(chatId).collect { messages ->
                _uiState.update { state ->
                    if (state.activeChatId != chatId) return@update state
                    val roomUi = messages.map { ChatMessageMapping.toUi(it) }
                    // Merge: use Room data, but preserve the in-flight streaming
                    // assistant message (with its live partial text) when active.
                    val streamingId = state.streamingMessageId
                    val streamingMsg = state.messages.firstOrNull { it.id == streamingId }
                    val merged = if (streamingId != null && streamingMsg != null) {
                        // Drop any stale Room version of the streaming placeholder
                        // (it won't exist until persisted) and append the live one.
                        roomUi.filterNot { it.id == streamingId } + streamingMsg
                    } else {
                        roomUi
                    }
                    // Safety net: the message list is keyed by id in LazyColumn,
                    // so a duplicate id here would crash the list at measure time.
                    state.copy(messages = merged.distinctBy { it.id })
                }
            }
        }
    }

    // ---- Sending / generation ----

    /**
     * True when the prompt is on its way and the message box can be emptied. If it cannot be saved it comes back
     * as [ChatUiState.returnedDraft]. [onAccepted] runs later, once the model takes the prompt.
     */
    internal fun sendFromComposer(text: String, imageUri: String?, onAccepted: () -> Unit = {}): Boolean =
        sendMessage(text, imageUri, onAccepted)

    internal fun draftReturned() = _uiState.update { it.copy(returnedDraft = null) }

    private fun sendMessage(rawText: String, imageUri: String?, onAccepted: () -> Unit = {}): Boolean {
        val state = _uiState.value
        val files = state.draftDocumentIds
        val text = promptText(rawText, imageUri != null, files)
        if (text.isEmpty() && imageUri == null) return false
        if (state.generation == GenerationState.GENERATING) return false
        if (!state.isModelReady) {
            _uiState.update { it.copy(error = ChatError(appContext.getString(R.string.chat_error_model_still_loading))) }
            return false
        }
        val now = System.currentTimeMillis()
        val sending = SendingPrompt(
            UiChatMessage(id = UUID.randomUUID().toString(), isUser = true, text = text, timestamp = now, imagePath = imageUri),
            UiChatMessage(id = UUID.randomUUID().toString(), isUser = false, text = "", isStreaming = true, timestamp = now),
            files
        )
        return launchTurn(sending = sending, typed = rawText) {
            // Test the actual model at dispatch before copying the attachment, clearing a draft, or writing Room.
            if (imageUri != null && !modelManager.isVisionModelLoaded) {
                error(appContext.getString(ModelVisionSupport.visionUnsupportedMessageRes()))
            }
            requireInputCanFit(text, if (imageUri == null) 0 else 1)
            val activeChatId = state.activeChatId ?: run {
                val modelId = activeModel?.modelId ?: modelManager.loadedModelId ?: error(appContext.getString(R.string.chat_error_model_not_ready))
                TinyLog.i(TAG, "JOURNEY: no active chat — creating one for model $modelId")
                // Carry the pre-first-message UI toggle into the chat row —
                // otherwise the entity default (false) silently drops the
                // tool the user already enabled before sending.
                val webSearchEnabled = _uiState.value.webSearchEnabled
                val chatId = chatRepository.createChat(
                    modelId = modelId,
                    title = text.take(40),
                    webSearchEnabled = webSearchEnabled,
                    toolSelection = _uiState.value.toolSelection
                ).id
                TinyLog.i(
                    TAG,
                    "JOURNEY: chat created (id=$chatId) with webSearchEnabled=$webSearchEnabled"
                )
                withContext(Dispatchers.Main.immediate) {
                    savedStateHandle["chatId"] = chatId
                    _uiState.update { it.copy(activeChatId = chatId) }
                }
                // Settings can be saved before a first typed or spoken prompt.
                val pending = state.inferenceSettings.copy(thinkingOverride = null)
                if (pending != InferenceSettings()) chatRepository.updateInferenceSettings(chatId, pending)
                rebuildSession(chatId)
                chatId
            }
            TinyLog.i(
                TAG,
                "JOURNEY: chat=$activeChatId session=${if (session != null) "live" else "null"} " +
                    "webSearch(global=${state.webSearchAvailable}, chat=${state.webSearchEnabled}) " +
                    "contextUsage=${state.contextUsage.usedTokens}/${state.contextUsage.maxTokens}"
            )

            if (session == null || sessionModelId != modelManager.loadedModelId) rebuildSession(activeChatId)
            val imageCount = if (imageUri == null) 0 else 1
            val rawPrompt = text.ifBlank { appContext.getString(R.string.chat_default_photo_prompt) }
            // Admit the original turn using the exact runtime configuration before
            // saving it or clearing any draft. Search can only spend spare room.
            prepareGenerationContext(activeChatId, rawPrompt, imageCount, emptySet())
            requireCurrentInputFits(rawPrompt, imageCount)
            val augmentation = augment(activeChatId, text, rawPrompt, imageCount, emptySet(), files)

            // Copy only after the original turn passes admission. A rejected
            // composer send has neither a message row nor an orphaned photo.
            val savedImagePath = imageUri?.let { copyPickedImage(activeChatId, it) }
            if (imageUri != null && savedImagePath == null) {
                currentCoroutineContext().ensureActive()
                error(appContext.getString(R.string.chat_error_photo_unreadable))
            }
            val assistantId = sending.reply.id
            // Saved with its files or not at all: Stop must not leave it both in the chat and in the message box.
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                val userMessage = savePrompt(activeChatId, sending, savedImagePath)
                _uiState.update { s ->
                    // The Room observer can deliver the persisted user message while
                    // saveMessage() is still suspended (invalidation + re-query emit
                    // before this update runs). Appending it again would create two
                    // items with the same id and crash LazyColumn, which keys
                    // messages by id — so only append when it is not already present.
                    val withUserMessage =
                        if (s.messages.any { it.id == userMessage.id }) s.messages
                        else s.messages + ChatMessageMapping.toUi(userMessage)
                    s.copy(
                        generation = GenerationState.GENERATING,
                        sending = null,
                        draftDocumentIds = s.draftDocumentIds - files.toSet(),
                        messageDocumentIds = if (files.isEmpty()) s.messageDocumentIds else s.messageDocumentIds + (userMessage.id to files),
                        streamingMessageId = assistantId,
                        messages = withUserMessage + sending.reply
                    )
                }
            }

            // Title the chat from the first message.
            if (chatRepository.messageCount(activeChatId) <= 1) {
                chatRepository.renameChat(activeChatId, text.take(40))
            }

            runGeneration(
                activeChatId,
                assistantId,
                augmentation.prompt,
                listOfNotNull(savedImagePath),
                augmentation.sources,
                excludeFromRestore = setOf(sending.prompt.id),
                files = augmentation.files,
                onAccepted = onAccepted
            )
        }
    }

    private suspend fun savePrompt(chatId: String, sending: SendingPrompt, photo: String?): ChatMessage {
        val message = ChatMessage(
            id = sending.prompt.id,
            chatId = chatId,
            role = ChatMessage.Role.USER,
            content = sending.prompt.text,
            tokenCount = SessionBudget.estimateTokens(sending.prompt.text),
            createdAt = System.currentTimeMillis(),
            isComplete = true,
            imagePath = photo
        )
        chatRepository.saveMessage(message)
        if (sending.documentIds.isNotEmpty()) documents.sent(chatId, message.id, sending.documentIds)
        return message
    }

    /** A file without words is a question too. */
    private fun promptText(raw: String, hasPhoto: Boolean, files: List<String>): String = raw.trim().ifEmpty {
        if (hasPhoto || files.isEmpty()) "" else appContext.getString(R.string.documents_starter_summary)
    }

    /**
     * Copies a picked photo (content URI) into app-private storage, downscaled
     * so a 12 MP camera shot doesn't blow the vision encoder's budget.
     * Returns the absolute file path, or null when the image is unreadable.
     */
    private suspend fun copyPickedImage(chatId: String, uriString: String): String? =
        withContext(Dispatchers.IO) {
            try {
                val uri = android.net.Uri.parse(uriString)
                val dir = java.io.File(appContext.filesDir, "chat_images").apply { mkdirs() }
                val target = java.io.File(dir, "${chatId}_${java.util.UUID.randomUUID()}.jpg")
                val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext null
                val processed = com.ai.tinymodels.feature.chat.util.ImageAttachmentProcessor.decodeAndProcess(bytes)
                    ?: return@withContext null
                target.writeBytes(processed)
                TinyLog.i(TAG, "JOURNEY: photo saved for vision (${target.length()} bytes): ${target.absolutePath}")
                target.absolutePath
            } catch (t: Throwable) {
                TinyLog.w(TAG, "Photo copy failed: ${t.message}")
                null
            }
        }

    /** Prompt sent to the model for a turn, plus any web sources to show with the reply. */
    private data class PromptAugmentation(
        val prompt: String,
        val sources: List<WebSearchResult> = emptyList(),
        /** Names of the files the model was given or asked about. */
        val files: List<String> = emptyList()
    )

    /** What the model is sent for one message: its documents or a web search, and the reply language. */
    private suspend fun augment(
        chatId: String, text: String, rawPrompt: String, images: Int, excludeFromRestore: Set<String>,
        /** Files sent with this prompt. The question is about them; without any it is about all of the chat's. */
        files: List<String>
    ): PromptAugmentation {
        val evidence = fromDocuments(chatId, text, rawPrompt, images, excludeFromRestore, files)
            ?: maybeAugmentWithSearch(chatId, text, rawPrompt, images)
        val directed = ReplyDirections.remind(evidence.prompt, _uiState.value.replyLanguage)
        val active = session
        val fits = active == null ||
            inputBudgetFor(active).fits(SessionBudget.promptTokens(directed, images), active.estimatedTokensInContext)
        return if (fits) evidence.copy(prompt = directed) else evidence
    }

    /** Null when this chat has no documents. Older turns make room for the passages if they have to. */
    private suspend fun fromDocuments(
        chatId: String, text: String, rawPrompt: String, images: Int, excludeFromRestore: Set<String>, files: List<String>
    ): PromptAugmentation? {
        val ids = files.ifEmpty { documents.idsForChat(chatId) }.ifEmpty { return null }
        documents.keepReady(chatRuntimeOwner)
        val previous = chatRepository.getMessages(chatId)
            .lastOrNull { it.role == ChatMessage.Role.USER && it.id !in excludeFromRestore }?.content
        val evidence = documents.evidence(
            ids, text.ifBlank { rawPrompt }, previous, Evidence.budget(autoContextBudget())
        ) ?: return null
        val wanted = DocumentPrompt.build(evidence.passages, rawPrompt, evidence.whole) { inputCanFit(it, images) }
        prepareGenerationContext(chatId, wanted.prompt, images, excludeFromRestore)
        val active = session ?: return null
        val budget = inputBudgetFor(active)
        val built = DocumentPrompt.build(evidence.passages, rawPrompt, evidence.whole) {
            budget.fits(SessionBudget.promptTokens(it, images), active.estimatedTokensInContext)
        }
        TinyLog.i(TAG, "JOURNEY: documents — ${built.used.size} of ${evidence.passages.size} passages, whole=${evidence.whole}")
        val library = _uiState.value.library
        return PromptAugmentation(
            built.prompt, built.used.map(DocumentSource::of),
            files.mapNotNull { id -> library.firstOrNull { it.id == id }?.name }.ifEmpty { built.used.map { it.documentName } }.distinct()
        )
    }

    /**
     * App-side auto-search (primary trigger). Tiny on-device models often skip
     * tool calls entirely — this does not need their cooperation.
     *
     * Returns the prompt to send and the sources that informed it (shown under
     * the reply). The raw user message is still what gets persisted; only this
     * turn's prompt is augmented. Sources are kept in [lastSearchSources] for
     * follow-up recall.
     */
    private suspend fun maybeAugmentWithSearch(
        chatId: String, text: String, rawPrompt: String, images: Int
    ): PromptAugmentation {
        val bare = PromptAugmentation(rawPrompt)
        if (!_uiState.value.webSearchAvailable || !_uiState.value.webSearchEnabled) return bare
        val active = session ?: return bare
        val budget = inputBudgetFor(active)
        val occupied = active.estimatedTokensInContext
        val fits: (String) -> Boolean = { budget.fits(SessionBudget.promptTokens(it, images), occupied) }
        fun recall(sources: List<WebSearchResult>): PromptAugmentation {
            val bounded = WebSearchPrompt.boundedRecallPrompt(sources, rawPrompt, fits = fits)
            return PromptAugmentation(bounded.prompt, bounded.sources)
        }
        // Fresh search when the message wants live info, or when the user
        // pinned "always search" for this chat.
        val always = _uiState.value.webSearchAlways
        if (always || WebSearchQuery.needsWebSearch(text)) {
            val previous = chatRepository.getMessages(chatId)
                .filter { it.role == ChatMessage.Role.USER }
                .takeLast(3)
                .map { it.content }
            val sent = WebSearchQuery.searchQueryFrom(text, previous)
            if (sent.isBlank()) {
                if (!always) return bare
                // Always-on but no usable query: fall through to recall.
            } else {
                return try {
                    searchProgress.track(sent) {
                        val started = System.currentTimeMillis()
                        val pageBudget = SearchBudget.pageChars(modelManager.activeMaxNumTokens)
                        val results = timelineSearch.search(sent, pageBudgetChars = pageBudget)
                        val ms = System.currentTimeMillis() - started
                        if (results.isNotEmpty) {
                            TinyLog.i(
                                TAG,
                                "JOURNEY: web_search auto (${results.results.size} results, lead=${results.leadText.length} chars) in ${ms}ms for \"$sent\""
                            )
                            val bounded = WebSearchPrompt.boundedSearchPrompt(results, rawPrompt, fits = fits)
                            if (bounded.sources.isEmpty()) lastSearchSources.remove(chatId)
                            else lastSearchSources[chatId] = bounded.sources
                            return@track PromptAugmentation(bounded.prompt, bounded.sources)
                        } else {
                            TinyLog.w(
                                TAG,
                                "JOURNEY: web_search auto empty (blocked=${results.blocked}) in ${ms}ms for \"$sent\""
                            )
                            if (results.blocked) {
                                val noted = "$rawPrompt\n\n(Note: live web search was blocked; say so.)"
                                return@track if (fits(noted)) PromptAugmentation(noted) else bare
                            }
                            val prior = lastSearchSources[chatId].orEmpty()
                            if (prior.isNotEmpty()) {
                                return@track recall(prior)
                            }
                            return@track bare
                        }
                    }
                } catch (e: WebSearchException) {
                    TinyLog.w(TAG, "JOURNEY: web_search auto failed: ${e.message}")
                    bare
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    TinyLog.w(TAG, "JOURNEY: web_search auto failed unexpectedly: ${e.message}")
                    bare
                }
            }
        }
        // Follow-up with no fresh need: re-show prior sources so the model
        // does not invent or refuse ("what is the model name" after an answer).
        val prior = lastSearchSources[chatId].orEmpty()
        if (prior.isNotEmpty() && WebSearchQuery.readsAsFollowUp(text)) {
            TinyLog.i(TAG, "JOURNEY: web_search recall (${prior.size} sources) for follow-up \"$text\"")
            return recall(prior)
        }
        return bare
    }

    /**
     * Own the entire turn (including rebuild and search) with one cancellable job.
     * A retry replaces only the live bubble. Room keeps the previous answer until
     * a nonblank replacement finishes and is saved successfully under the same ID.
     */
    private fun launchTurn(
        previous: UiChatMessage? = null, sending: SendingPrompt? = null, typed: String = "", block: suspend () -> Unit
    ): Boolean {
        val before = _uiState.value
        if (!before.canSend) return false
        // Voice Mode keeps what was said itself.
        fun ChatUiState.putBack(): ChatUiState {
            val unsaved = this.sending ?: return this
            return copy(sending = null, returnedDraft = if (before.voiceModeActive) null else ReturnedDraft(typed, unsaved.prompt.imagePath))
        }
        val oldSources = before.activeChatId?.let { lastSearchSources[it] }
        var timeline = ReplyTimeline.start()
        val requestedServer = serverControlsModel()
        val source = if (before.voiceModeActive) ServerTurnSource.VOICE else ServerTurnSource.CHAT
        var dispatched = false
        _uiState.update { it.copy(generation = GenerationState.GENERATING, error = null, serverQueued = false, sending = sending, returnedDraft = null) }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Install ownership before the first suspension, even on an inline dispatcher.
            generationJob = currentCoroutineContext()[Job]
            try {
                // Reserve FIFO order before awaiting room configuration so later API work
                // cannot overtake an already submitted local turn.
                ServerDispatch.local(source, onQueued = { waiting ->
                    _uiState.update { it.copy(serverQueued = waiting) }
                }) { resolved ->
                    configurationMutex.withLock { currentCoroutineContext().ensureActive() }
                    if (resolved == null && requestedServer) throw ServerModelUnavailable()
                    withContext(dispatchers.default) {
                        if (resolved != null) {
                            bindServerModel(resolved)
                        } else if (sessionBoundToServer) {
                            // After Stop, never reuse a wrapper bound to the previous sharing lease.
                            configurationMutex.withLock {
                                nativeMutex.withLock {
                                    session?.close()
                                    session = null
                                    sessionModelId = null
                                    sessionBoundToServer = false
                                }
                            }
                        }
                        currentCoroutineContext().ensureActive()
                        if (_uiState.value.activeChatId != before.activeChatId) throw CancellationException("Room changed")
                        timeline = ReplyTimeline.start()
                        dispatched = true
                        _uiState.update { it.copy(serverQueued = false, replyTimeline = timeline) }
                        block()
                    }
                }
            } catch (failure: Throwable) {
                // A completed save wins a racing Stop. Never undo a later turn.
                if (_uiState.value.generation == GenerationState.IDLE ||
                    generationJob !== currentCoroutineContext()[Job]
                ) return@launch
                if (!dispatched) {
                    // Cancellation or rejection in the queue never writes messages or an attempt timeline.
                    _uiState.update {
                        it.putBack().copy(generation = GenerationState.IDLE, serverQueued = false,
                            error = if (failure is CancellationException) null else ChatError(friendlyGenerationError(failure)))
                    }
                    return@launch
                }
                val stoppedAt = System.nanoTime()
                val outcome = if (failure is CancellationException) ReplyOutcome.CANCELLED else ReplyOutcome.FAILED
                withContext(NonCancellable + dispatchers.default) {
                    val state = _uiState.value
                    val partial = state.messages.firstOrNull { it.id == state.streamingMessageId }
                    val chatId = state.activeChatId
                    // It already looked sent, so leaving the screen keeps it in the chat. There is no message box to put it back in.
                    if (state.sending != null && chatId != null && !viewModelScope.isActive) {
                        val left = state.sending
                        runCatching { savePrompt(chatId, left, left.prompt.imagePath?.let { copyPickedImage(chatId, it) }) }
                            .onFailure { TinyLog.w(TAG, "Unable to keep the prompt", it) }
                    }
                    // A chat made for this prompt goes again with it, or an empty one would stay in the list.
                    val emptyChat = chatId.takeIf { state.sending != null && before.activeChatId == null }
                        ?.takeIf { chatRepository.messageCount(it) == 0 }
                    // A cancelled/failed native session may contain a discarded partial.
                    // The next send must replay the committed transcript first.
                    sessionModelId = null
                    if (previous != null && chatId != null) {
                        if (oldSources == null) lastSearchSources.remove(chatId)
                        else lastSearchSources[chatId] = oldSources
                    }
                    val terminal = state.replyTimeline
                        ?.takeIf { it.startedAtNanos == timeline.startedAtNanos }
                        ?.finish(outcome, stoppedAt)
                    if (emptyChat != null) {
                        runCatching { chatRepository.deleteChat(emptyChat) }
                            .onFailure { TinyLog.w(TAG, "Unable to remove an empty chat", it) }
                        withContext(Dispatchers.Main.immediate) { savedStateHandle["chatId"] = "new" }
                    } else if (chatId != null && terminal != null) {
                        runCatching {
                            if (previous == null && partial != null &&
                                (partial.text.isNotBlank() || partial.thinking.isNotBlank())
                            ) {
                                persistAssistant(
                                    chatId, partial.id, partial.text, isComplete = false,
                                    webSearchSources = partial.webSearchSources, thinking = partial.thinking,
                                    timeline = terminal
                                )
                            } else {
                                // A failed retry keeps its original answer. Stop before
                                // the first chunk likewise has no assistant row to save.
                                chatRepository.saveReplyActivity(chatId, ReplyActivityCodec.encode(terminal))
                            }
                        }.onFailure { TinyLog.w(TAG, "Unable to save interrupted turn", it) }
                    }
                    val error = if (failure is CancellationException) null
                        else ChatError(friendlyGenerationError(failure))
                    _uiState.update { current ->
                        current.putBack().copy(
                            generation = GenerationState.IDLE,
                            activeChatId = current.activeChatId.takeIf { emptyChat == null || it != emptyChat },
                            streamingMessageId = null,
                            error = error,
                            replyTimeline = if (current.activeChatId == chatId) terminal else current.replyTimeline,
                            contextUsage = if (previous != null) before.contextUsage else current.contextUsage,
                            messages = current.messages.mapNotNull { message ->
                                when {
                                    message.id != current.streamingMessageId -> message
                                    previous != null -> previous
                                    message.text.isBlank() && message.thinking.isBlank() -> null
                                    else -> message.copy(isStreaming = false, isInterrupted = true)
                                }
                            }
                        )
                    }
                }
            }
        }
        return true
    }

    private fun inputBudgetFor(active: ChatSession?) =
        active?.inputBudget ?: SessionInputBudget(autoContextBudget())

    private fun inputCanFit(text: String, images: Int): Boolean {
        val current = session.takeIf { sessionModelId == modelManager.loadedModelId }
        return inputBudgetFor(current).fits(SessionBudget.promptTokens(text, images))
    }

    private fun requireCurrentInputFits(text: String, images: Int): ChatSession {
        val active = session ?: error(
            _uiState.value.error?.message ?: appContext.getString(R.string.chat_error_no_active_conversation)
        )
        if (!inputBudgetFor(active).fits(SessionBudget.promptTokens(text, images), active.estimatedTokensInContext)) {
            throw ContextBudgetExceededException()
        }
        return active
    }

    /** Keep a draft in the composer if it cannot fit even in an empty chat. */
    internal fun validateDraftContext(text: String, hasPhoto: Boolean): Boolean {
        if (serverControlsModel() || inputCanFit(text, if (hasPhoto) 1 else 0)) return true
        _uiState.update { it.copy(error = ChatError(appContext.getString(R.string.chat_error_context_too_long))) }
        return false
    }

    private fun requireInputCanFit(text: String, images: Int) {
        if (!inputCanFit(text, images)) throw ContextBudgetExceededException()
    }

    private suspend fun prepareGenerationContext(
        chatId: String,
        prompt: String,
        images: Int,
        excludeFromRestore: Set<String>
    ) {
        requireInputCanFit(prompt, images)
        val pending = SessionBudget.promptTokens(prompt, images)
        val active = session ?: return
        if (inputBudgetFor(active).fits(pending, active.estimatedTokensInContext)) return

        _uiState.update { it.copy(isCompacting = true) }
        try {
            val chat = chatRepository.getChat(chatId)
            val message = if (chat != null) withContext(dispatchers.io) {
                compactInternal(chatId, active, chat, excludeFromRestore, pending)
            } else null
            // A very recent turn may consume the window by itself, leaving
            // nothing to summarize. Still retry with a strictly trimmed history.
            if (session === active) rebuildSession(chatId, excludeFromRestore, pending)
            if (message != null) _uiState.update { it.copy(compactionMessage = message) }
        } finally {
            _uiState.update { it.copy(isCompacting = false) }
        }
    }

    private suspend fun runGeneration(
        chatId: String,
        assistantId: String,
        prompt: String,
        imagePaths: List<String> = emptyList(),
        webSearchSources: List<WebSearchResult> = emptyList(),
        excludeFromRestore: Set<String>,
        files: List<String> = emptyList(),
        onAccepted: () -> Unit = {}
    ) {
        prepareGenerationContext(chatId, prompt, imagePaths.size, excludeFromRestore)
        var latest = ChatStreamChunk.EMPTY
        val stats = nativeMutex.withLock {
            val activeSession = requireCurrentInputFits(prompt, imagePaths.size)
            withContext(Dispatchers.Main.immediate) { onAccepted() }
            val timer = ReplyTimer(assistantId)
            val supplied = (sessionInputs ?: ReplyInputs()).copy(
                photoCount = imagePaths.size, webSourceCount = webSearchSources.count { !it.isDocument }, documents = files
            ).bounded()
            val attempt = _uiState.value.replyTimeline?.startedAtNanos
            val observer = PromptDispatchObserver {
                val now = System.nanoTime()
                _uiState.update { state ->
                    val timeline = state.replyTimeline
                    if (state.activeChatId != chatId || state.streamingMessageId != assistantId ||
                        timeline == null || timeline.startedAtNanos != attempt
                    ) state else state.copy(replyTimeline = timeline.promptDispatched(supplied, now))
                }
            }
            withContext(observer) {
                activeSession.send(prompt, imagePaths).collect { chunk ->
                    timer.onChunk(chunk.answer)
                    _uiState.update { state ->
                        if (state.activeChatId != chatId || state.streamingMessageId != assistantId) return@update state
                        val timeline = state.replyTimeline?.takeIf { it.startedAtNanos == attempt }
                        // Fallback for sessions that only expose a nonempty stream.
                        // It does not prove that the model relied on any skill or photo.
                        val observed = timeline?.let {
                            if (it.inputs == null &&
                                (chunk.answer.isNotBlank() || chunk.thinking.isNotBlank())
                            ) it.copy(inputs = supplied) else it
                        }
                        state.copy(
                            replyTimeline = observed?.onChunk(latest, chunk) ?: state.replyTimeline,
                            messages = state.messages.map { message ->
                                if (message.id == assistantId) message.copy(
                                    text = chunk.answer,
                                    thinking = chunk.thinking,
                                    segments = chunk.segments,
                                    photoPercent = chunk.photoPercent,
                                    webSearchSources = webSearchSources
                                ) else message
                            }
                        )
                    }
                    latest = chunk
                }
            }
            timer.finish(latest.answer, latest.thinking)
        }
        val finishedAtNanos = System.nanoTime()
        currentCoroutineContext().ensureActive()
        if (latest.answer.isBlank()) error(appContext.getString(R.string.chat_error_generation_failed))

        // Passages are only needed once. The next turn starts again from the saved conversation, which
        // is cheaper than summarizing them.
        val dropPassages = webSearchSources.any { it.isDocument }
        val compactAfter = !dropPassages && (session?.estimatedTokensInContext ?: 0) >=
            (autoContextBudget() * COMPACTION_HEADROOM).toInt()
        // Once the commit starts, publish the same result in Room and the UI even
        // if Stop is tapped while the transaction is finishing.
        withContext(NonCancellable) {
            val finishedAt = System.currentTimeMillis()
            val terminal = _uiState.value.takeIf { it.activeChatId == chatId }
                ?.replyTimeline?.finish(ReplyOutcome.COMPLETE, finishedAtNanos)
            persistAssistant(
                chatId, assistantId, latest.answer, isComplete = true, completedAt = finishedAt,
                webSearchSources = webSearchSources, thinking = latest.thinking, timeline = terminal
            )
            updateContextUsage()
            if (dropPassages) sessionModelId = null
            _uiState.update { state ->
                state.copy(
                    // Do not admit a new turn between committing the reply and
                    // compacting it. Voice Mode also waits for IDLE before listening.
                    generation = if (compactAfter) GenerationState.GENERATING else GenerationState.IDLE,
                    isCompacting = compactAfter,
                    streamingMessageId = null,
                    lastReplyStats = stats,
                    replyTimeline = if (state.activeChatId == chatId) terminal else state.replyTimeline,
                    messages = state.messages.map { message ->
                        if (message.id == assistantId) message.copy(
                            text = latest.answer, thinking = latest.thinking, segments = latest.segments,
                            tokenCount = SessionBudget.estimateTokens(latest.answer + latest.thinking),
                            isStreaming = false, completedAt = finishedAt, webSearchSources = webSearchSources
                        ) else message
                    }
                )
            }
        }
        if (compactAfter) {
            try {
                maybeCompact(chatId)
            } finally {
                _uiState.update { it.copy(isCompacting = false, generation = GenerationState.IDLE) }
            }
        }
        if (inAppReviewManager.recordSuccessfulChatAndShouldPrompt()) reviewRequestRelay.request()
    }

    private fun cancelGeneration() {
        if (!_uiState.value.isCompacting && _uiState.value.generation == GenerationState.GENERATING) {
            generationJob?.cancel()
        }
    }

    private fun regenerate(replyId: String) {
        val state = _uiState.value
        if (!state.canRegenerate(replyId)) return
        val chatId = state.activeChatId ?: return
        val reply = state.messages.last()
        val prompt = state.messages[state.messages.lastIndex - 1]
        launchTurn(previous = reply) {
            requireReplayPhoto(prompt.imagePath)
            val suffix = chatRepository.getMessages(chatId).takeLast(2)
            if (suffix.map { it.id } != listOf(prompt.id, reply.id)) {
                error(appContext.getString(R.string.chat_edit_stale))
            }
            replayPrompt(chatId, prompt, replyId)
        }
    }

    private fun editMessage(event: ChatEvent.EditMessage) {
        val state = _uiState.value
        if (!state.canSend) return
        val chatId = state.activeChatId ?: return
        val original = state.messages.firstOrNull { it.isUser && it.id == event.messageId } ?: return
        val had = filesOf(original)
        val files = event.files ?: had
        val text = promptText(event.newText, files.photo != null, files.documentIds)
        if (text.isEmpty() && files.isEmpty) return
        if (text == original.text.trim() && files == had) return
        _uiState.update { it.copy(promptEdit = null) }

        launchTurn {
            requireReplayPhoto(files.photo)
            requireInputCanFit(text, if (files.photo == null) 0 else 1)
            val newPhoto = files.photo?.takeIf { it != original.imagePath }?.let {
                copyPickedImage(chatId, it) ?: error(appContext.getString(R.string.chat_error_photo_unreadable))
            }
            val before = chatRepository.getMessages(chatId).map { it.id }
            // Switching the visible chat and its saved ID is part of committing
            // the edit. Stop can cancel the new answer, not half of the edit.
            val (chat, prompt) = withContext(NonCancellable) {
                val chat = chatRepository.editPrompt(chatId, event.messageId, text, event.confirmedRemovalIds, newPhoto ?: files.photo)
                if (chat == null) {
                    newPhoto?.let { java.io.File(it).delete() }
                    error(appContext.getString(R.string.chat_edit_stale))
                }
                val messages = chatRepository.getMessages(chat.id).map(ChatMessageMapping::toUi)
                val prompt = messages.last()
                if (chat.id == chatId) documents.edited(chatId, prompt.id, files.documentIds, event.confirmedRemovalIds.orEmpty())
                else documents.copied(chatId, chat.id, before.zip(messages.dropLast(1).map { it.id }).toMap(), prompt.id, files.documentIds)
                withContext(Dispatchers.Main.immediate) {
                    savedStateHandle["chatId"] = chat.id
                    if (chat.id != chatId) savedStateHandle.remove<String>(ROOM_THINKING)
                    _uiState.update {
                        val settings = chat.inferenceSettings.copy(
                            thinkingOverride = if (chat.id == chatId) it.inferenceSettings.thinkingOverride else null
                        )
                        it.withInference(settings).copy(
                            activeChatId = chat.id,
                            messages = messages,
                            compactedSummary = chat.compactedSummary,
                            compactionCount = chat.compactionCount,
                            compactionMessage = null,
                            webSearchEnabled = chat.webSearchEnabled,
                            lastReplyStats = null
                        )
                    }
                    observeMessages(chat.id)
                }
                lastSearchSources.remove(chat.id)
                chat to prompt
            }
            replayPrompt(chat.id, prompt, UUID.randomUUID().toString())
        }
    }

    private fun requireReplayPhoto(photo: String?) {
        if (photo != null && !modelManager.isVisionModelLoaded) {
            error(appContext.getString(R.string.chat_error_vision_photos))
        }
    }

    private suspend fun replayPrompt(chatId: String, prompt: UiChatMessage, replyId: String) {
        currentCoroutineContext().ensureActive()
        val placeholder = UiChatMessage(
            id = replyId, isUser = false, text = "", isStreaming = true,
            timestamp = System.currentTimeMillis()
        )
        _uiState.update { state ->
            state.copy(
                streamingMessageId = replyId,
                messages = state.messages.filterNot { it.id == replyId } + placeholder
            )
        }
        // Exclude both sides of a retry: the old answer is still in Room and
        // the user prompt (including its photo) is about to be sent once.
        rebuildSession(chatId, excludeMessageIds = setOf(prompt.id, replyId))
        val rawPrompt = prompt.text.ifBlank { appContext.getString(R.string.chat_default_photo_prompt) }
        val images = listOfNotNull(prompt.imagePath)
        val excluded = setOf(prompt.id, replyId)
        prepareGenerationContext(chatId, rawPrompt, images.size, excluded)
        requireCurrentInputFits(rawPrompt, images.size)
        val augmentation = augment(chatId, prompt.text, rawPrompt, images.size, excluded, documents.idsForMessage(prompt.id))
        runGeneration(chatId, replyId, augmentation.prompt, images, augmentation.sources, excluded, augmentation.files)
    }

    private suspend fun persistAssistant(
        chatId: String,
        id: String,
        text: String,
        isComplete: Boolean,
        completedAt: Long? = if (isComplete) System.currentTimeMillis() else null,
        webSearchSources: List<WebSearchResult> = emptyList(),
        thinking: String = "",
        timeline: ReplyTimeline?
    ) {
        if (text.isBlank() && thinking.isBlank()) return
        chatRepository.saveMessage(
            ChatMessage(
                id = id,
                chatId = chatId,
                role = ChatMessage.Role.ASSISTANT,
                content = text,
                tokenCount = SessionBudget.estimateTokens(text + thinking),
                createdAt = System.currentTimeMillis(),
                isComplete = isComplete,
                completedAt = completedAt,
                webSearchSources = webSearchSources,
                thinking = thinking
            ),
            activityJson = ReplyActivityCodec.encode(timeline)
        )
    }

    private fun updateContextUsage() {
        val activeSession = session ?: return
        _uiState.update {
            it.copy(
                contextUsage = com.ai.tinymodels.feature.chat.model.ContextUsage(
                    usedTokens = activeSession.estimatedTokensInContext,
                    // Prefer the engine's actual loaded budget (clamped to the
                    // detected context window) over the raw user setting.
                    maxTokens = modelManager.activeMaxNumTokens
                        ?: it.detectedContextTokens
                        ?: it.contextUsage.maxTokens,
                    nearFull = activeSession.isContextNearFull
                )
            )
        }
    }

    // ---- Mapping / helpers ----

    /**
     * Maps raw engine failures to user-friendly messages. Notably, MediaPipe/
     * LiteRT-LM surfaces context-overflow as "Status code 13: Task failed with
     * large input Id" — translate that into actionable guidance.
     */
    private fun friendlyGenerationError(throwable: Throwable): String {
        if (throwable is ServerQueueFull) return appContext.getString(R.string.chat_server_queue_full)
        if (throwable is ServerModelUnavailable) return appContext.getString(R.string.server_model_unavailable)
        if (throwable is ContextBudgetExceededException) return appContext.getString(R.string.chat_error_context_too_long)
        val raw = throwable.message ?: return appContext.getString(R.string.chat_error_generation_failed)
        // Photo sent to a text-only model (or vision init skipped): the
        // native side reports a null vision executor / unavailable image input.
        if (raw.contains("vision executor", ignoreCase = true) ||
            raw.contains("TryLoadingVisionExecutor") ||
            raw.contains("image input", ignoreCase = true) ||
            raw.contains("TF_LITE_VISION_ENCODER") ||
            raw.contains("vision encoder", ignoreCase = true)
        ) {
            return appContext.getString(R.string.chat_error_vision_photos)
        }
        return if (raw.contains("Status code 13") || raw.contains("large input", ignoreCase = true)) {
            appContext.getString(R.string.chat_error_context_too_long)
        } else raw
    }

    /**
     * Maps native conversation-creation failures (rebuildSession path) to
     * user-facing text. Vision-encoder failures get the photo guidance; the
     * generic branch never leaks a native stack trace verbatim.
     */
    private fun friendlyConversationError(throwable: Throwable): String {
        if (throwable is ServerQueueFull) return appContext.getString(R.string.chat_server_queue_full)
        if (throwable is ServerModelUnavailable) return appContext.getString(R.string.server_model_unavailable)
        if (throwable is ContextBudgetExceededException) return appContext.getString(R.string.chat_error_context_too_long)
        if (ModelVisionSupport.isVisionEncoderError(throwable)) {
            return appContext.getString(ModelVisionSupport.visionUnsupportedMessageRes())
        }
        val raw = throwable.message?.takeIf { it.isNotBlank() }
            ?: return appContext.getString(R.string.chat_error_couldnt_start_conversation)
        return if (raw.contains("Status code 13") || raw.contains("large input", ignoreCase = true)) {
            appContext.getString(R.string.chat_error_history_too_long)
        } else if (raw.length > 200) {
            appContext.getString(R.string.chat_error_couldnt_start_conversation_retry)
        } else {
            raw
        }
    }

    private fun friendlyError(error: InferenceError): String = when (error) {
        is InferenceError.OutOfMemory -> appContext.getString(R.string.chat_error_out_of_memory)
        is InferenceError.ModelFileMissing -> appContext.getString(R.string.chat_error_model_file_missing_short)
        is InferenceError.BackendUnavailable -> appContext.getString(R.string.chat_error_no_backend)
        is InferenceError.LoadFailed -> error.message ?: appContext.getString(R.string.chat_error_failed_to_load)
        is InferenceError.GenerationFailed -> error.message ?: appContext.getString(R.string.chat_error_generation_failed)
        is InferenceError.UnsupportedFormat ->
            error.message ?: appContext.getString(R.string.chat_error_unsupported_format, error.format)
        InferenceError.NoModelLoaded -> appContext.getString(R.string.chat_error_no_model_loaded)
    }

    private fun updateInferenceSettings(settings: InferenceSettings) {
        val state = _uiState.value
        if (state.generation != GenerationState.IDLE || state.isCompacting || state.inferenceSettings == settings) return
        savedStateHandle[ROOM_THINKING] = settings.thinkingOverride?.name
        _uiState.update { it.withInference(settings) }
        val chatId = state.activeChatId ?: return
        val persisted = settings.copy(thinkingOverride = null)
        val write = state.inferenceSettings.copy(thinkingOverride = null) != persisted
        if (!write && state.thinkingMode == _uiState.value.thinkingMode) return
        configureSession(chatId) {
            if (write) chatRepository.updateInferenceSettings(chatId, persisted)
        }
    }

    override fun onCleared() {
        super.onCleared()
        generationJob?.cancel()
        session?.close()
        session = null
        // viewModelScope is cancelled before this block runs, so launch on the
        // ModelManager's own application-level scope which outlives the ViewModel.
        modelManager.unloadInBackground(chatRuntimeOwner)
        documents.release(chatRuntimeOwner)
    }
}
