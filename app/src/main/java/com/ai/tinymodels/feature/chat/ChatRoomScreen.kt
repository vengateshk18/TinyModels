package com.ai.tinymodels.feature.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import com.ai.tinymodels.core.ui.components.bottomBarInsets
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.SnackbarResult
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.feature.chat.voice.use
import com.ai.tinymodels.feature.chat.voice.KeepVoiceReady
import com.ai.tinymodels.feature.chat.voice.VoicesViewModel
import com.ai.tinymodels.feature.documents.ChatDocumentsSheet
import com.ai.tinymodels.feature.chat.components.ReplyLanguageSheet
import com.ai.tinymodels.domain.model.ChatWallpaper
import com.ai.tinymodels.feature.chat.wallpaper.ChatWallpaperLayer
import com.ai.tinymodels.feature.chat.wallpaper.showsChatWallpaper
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.voice.rememberMicPermission
import com.ai.tinymodels.feature.server.serverAwareModelPicker
import com.ai.tinymodels.feature.imagegen.GeneratedImageComposerHandoff
import com.ai.tinymodels.feature.imagegen.ImageChatHandoffViewModel
import com.ai.tinymodels.feature.chat.wallpaper.CustomChatWallpaperLayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.ai.tinymodels.feature.chat.components.ChatStarters
import com.ai.tinymodels.feature.chat.components.ChatInputBar
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.feature.chat.components.EditPromptSheet
import com.ai.tinymodels.feature.chat.components.InferenceSettingsSheet
import com.ai.tinymodels.feature.chat.components.ChatContentWidth
import com.ai.tinymodels.feature.chat.components.MessageBubble
import com.ai.tinymodels.feature.chat.components.ChatActivitySheet
import com.ai.tinymodels.feature.chat.components.ChatInsightsSheet
import com.ai.tinymodels.feature.chat.components.ChatRoomHeader
import com.ai.tinymodels.feature.chat.components.ModelFilePickerSheet
import com.ai.tinymodels.feature.chat.components.ModelLoadingDialog
import com.ai.tinymodels.feature.chat.model.ChatEvent
import com.ai.tinymodels.feature.chat.model.ChatScrollAnchorPolicy
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.ModelChipState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import com.ai.tinymodels.feature.chat.components.JumpToLatestButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import com.ai.tinymodels.feature.chat.model.GenerationState
import java.util.UUID

/**
 * Full-screen chat room for a single session (chatId from nav args).
 * Reuses MessageList + ChatInputBar. Scoped ChatViewModel via SavedStateHandle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    onBack: () -> Unit,
    onVoiceMode: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel(),
    chatWallpaper: ChatWallpaper = ChatWallpaper.PLAIN,
    onImageStudio: ((Boolean) -> Unit)? = null,
    generatedImageId: String? = null,
    generatedWallpaperId: String? = null,
    onGeneratedImageConsumed: () -> Unit = {},
    onGeneratedWallpaperConsumed: () -> Unit = {},
    onOpenTools: () -> Unit = {},
    onBrowseModels: () -> Unit = {},
    /** A document picked in the library to talk about in this new chat. */
    documentId: String? = null,
    onDocumentConsumed: () -> Unit = {},
    /** Typed on Home. It is sent as soon as the model is ready, unless it is changed first. */
    question: String? = null,
    onQuestionConsumed: () -> Unit = {}
) {
    LaunchedEffect(documentId) {
        if (documentId == null) return@LaunchedEffect
        viewModel.onEvent(ChatEvent.AttachDocument(documentId))
        onDocumentConsumed()
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Keep the draft scoped to the navigation entry even when a new chat gets its database ID.
    val draft = rememberSaveable(viewModel.chatId, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    // Survives turning the phone, so a changed question is never put back.
    var placedQuestion by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(question, draft.value.text) {
        if (question == null) return@LaunchedEffect
        if (placedQuestion != question) {
            draft.value = TextFieldValue(question, TextRange(question.length))
            placedQuestion = question
        } else if (draft.value.text != question) onQuestionConsumed()
    }
    val sendsQuestion = sendsHomeQuestion(question, draft.value.text, uiState.canSend, uiState.isModelReady)
    LaunchedEffect(sendsQuestion) {
        if (!sendsQuestion || question == null) return@LaunchedEffect
        onQuestionConsumed()
        if (viewModel.sendFromComposer(question, null)) draft.value = TextFieldValue()
    }

    // The first finished reply earns a Play in-app review request. The sheet
    // is drawn by Play, so it needs this screen's Activity.
    val reviewContext = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.reviewRequest.collect {
            var current: android.content.Context? = reviewContext
            while (current is android.content.ContextWrapper && current !is android.app.Activity) {
                current = current.baseContext
            }
            (current as? android.app.Activity)?.let { viewModel.requestInAppReview(it) }
        }
    }
    val downloadedFiles by viewModel.downloadedFiles.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val copyScope = rememberCoroutineScope()
    val handoff = if (onImageStudio != null) hiltViewModel<ImageChatHandoffViewModel>() else null
    val activeRoomId = uiState.activeChatId
    val wallpaperFlow = remember(handoff, activeRoomId) {
        if (handoff != null && activeRoomId != null) handoff.observeBackground(activeRoomId) else flowOf(null)
    }
    val customWallpaper by wallpaperFlow.collectAsStateWithLifecycle(initialValue = null)
    var generatedAttachment by rememberSaveable { mutableStateOf<String?>(null) }
    var openingStudio by remember { mutableStateOf(false) }
    val missingImage = stringResource(R.string.image_entry_missing_image)
    val wallpaperApplied = stringResource(R.string.image_entry_wallpaper_applied)
    val finishChat = stringResource(R.string.image_entry_finish_chat)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resumeAfterImageStudio() }

    GeneratedImageComposerHandoff(
        id = generatedImageId,
        handoff = handoff,
        draft = draft,
        onConsumed = onGeneratedImageConsumed,
        onAttachment = { generatedAttachment = it },
        onMissing = { copyScope.launch { snackbarHostState.showSnackbar(missingImage) } },
    )

    LaunchedEffect(generatedWallpaperId, handoff, activeRoomId) {
        val id = generatedWallpaperId ?: return@LaunchedEffect
        val roomId = activeRoomId ?: return@LaunchedEffect
        val importer = handoff ?: return@LaunchedEffect
        val applied = try {
            importer.setBackground(roomId, id)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        onGeneratedWallpaperConsumed()
        copyScope.launch { snackbarHostState.showSnackbar(if (applied) wallpaperApplied else missingImage) }
    }

    val copiedToClipboardMessage = stringResource(R.string.chat_room_copied_to_clipboard)
    var showModelPicker by remember { mutableStateOf(false) }
    val chooseModel = serverAwareModelPicker(uiState.serverControlsModel) { showModelPicker = true }
    var showInsights by rememberSaveable { mutableStateOf(false) }
    var showActivity by rememberSaveable { mutableStateOf(false) }
    var showDocuments by rememberSaveable { mutableStateOf(false) }
    var showReplyLanguage by rememberSaveable { mutableStateOf(false) }
    val pickDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onEvent(ChatEvent.AddDocument(uri))
    }
    val pickForEdit = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onEvent(ChatEvent.AddDocument(uri, toEdit = true))
    }
    val pickEditPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.onEvent(ChatEvent.SetEditPhoto(uri.toString()))
    }
    val webSearchQuery by viewModel.webSearchProgress.collectAsStateWithLifecycle()

    // Keep the screen awake while generating (Settings → Chat). Flag is
    // cleared on dispose so it never leaks into other screens.
    val holdAwake = uiState.keepScreenOn &&
        uiState.generation == com.ai.tinymodels.feature.chat.model.GenerationState.GENERATING
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(holdAwake) {
        view.keepScreenOn = holdAwake
        onDispose { view.keepScreenOn = false }
    }

    val context = LocalContext.current
    // Configuration-aware: redraws/refetches strings on locale or font-scale changes.
    val resources = LocalResources.current

    // ---- Voice output (TTS) ----
    val voices: VoicesViewModel = hiltViewModel()
    KeepVoiceReady(voices)
    val voice by voices.preferences.collectAsStateWithLifecycle()
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsRequested by remember { mutableStateOf(false) }
    var pendingSpeakText by remember { mutableStateOf<String?>(null) }
    var pendingSpeakMessageId by remember { mutableStateOf<String?>(null) }
    var manualTtsLoadingMessageId by remember { mutableStateOf<String?>(null) }
    var manualSpeakingMessageId by remember { mutableStateOf<String?>(null) }
    var manualUtteranceId by remember { mutableStateOf<String?>(null) }

    // Lazy-init TTS on demand (auto-speak enabled or per-message speak tap).
    LaunchedEffect(ttsRequested) {
        if (ttsRequested && tts == null) {
            val engine = TextToSpeech(context) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    copyScope.launch {
                        if (utteranceId != null && utteranceId == manualUtteranceId) {
                            viewModel.onEvent(ChatEvent.SetSpeaking(true))
                        }
                    }
                }

                private fun finished(utteranceId: String?) {
                    copyScope.launch {
                        if (utteranceId == null || utteranceId != manualUtteranceId) return@launch
                        manualUtteranceId = null
                        manualSpeakingMessageId = null
                        viewModel.onEvent(ChatEvent.SetSpeaking(false))
                    }
                }

                override fun onDone(utteranceId: String?) = finished(utteranceId)

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = finished(utteranceId)

                override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)
            })
            tts = engine
        }
    }

    fun stopSpeaking() {
        manualUtteranceId = null
        voices.stop()
        runCatching { tts?.stop() }
        manualSpeakingMessageId = null
        manualTtsLoadingMessageId = null
        pendingSpeakMessageId = null
        pendingSpeakText = null
        viewModel.onEvent(ChatEvent.SetSpeaking(false))
    }

    fun speakMessageText(messageId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        // Toggle stop if already speaking/loading this message.
        if (manualSpeakingMessageId == messageId || manualTtsLoadingMessageId == messageId || pendingSpeakMessageId == messageId) {
            stopSpeaking()
            return
        }
        voices.stop()
        val natural = voices.naturalVoice()
        if (natural != null) {
            runCatching { tts?.stop() }
            manualUtteranceId = "natural-$messageId"
            manualSpeakingMessageId = messageId
            pendingSpeakText = null
            pendingSpeakMessageId = null
            viewModel.onEvent(ChatEvent.SetSpeaking(true))
            voices.read(natural, trimmed) {
                manualUtteranceId = null
                manualSpeakingMessageId = null
                viewModel.onEvent(ChatEvent.SetSpeaking(false))
            }
            return
        }
        ttsRequested = true
        manualUtteranceId = null
        manualSpeakingMessageId = null
        manualTtsLoadingMessageId = null
        pendingSpeakMessageId = null
        pendingSpeakText = null

        val engine = tts
        if (engine != null && ttsReady) {
            // Interrupt anything already playing and speak the selected message.
            runCatching { engine.stop() }
            manualSpeakingMessageId = messageId
            val utteranceId = "manual-${messageId}-${UUID.randomUUID()}"
            manualUtteranceId = utteranceId
            engine.use(voice, voices.speechLocale())
            engine.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } else {
            manualTtsLoadingMessageId = messageId
            pendingSpeakMessageId = messageId
            pendingSpeakText = trimmed
        }
    }

    // Speak pending on-demand text once TTS becomes ready.
    LaunchedEffect(ttsReady, pendingSpeakText, pendingSpeakMessageId) {
        val engine = tts
        val pending = pendingSpeakText
        val msgId = pendingSpeakMessageId
        if (engine != null && ttsReady && !pending.isNullOrBlank() && !msgId.isNullOrBlank()) {
            runCatching { engine.stop() }
            manualTtsLoadingMessageId = null
            manualSpeakingMessageId = msgId
            val utteranceId = "manual-${msgId}-${UUID.randomUUID()}"
            manualUtteranceId = utteranceId
            engine.use(voice, voices.speechLocale())
            engine.speak(pending, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            pendingSpeakText = null
            pendingSpeakMessageId = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val hadUtterance = manualUtteranceId != null
            manualUtteranceId = null
            voices.stop()
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            if (hadUtterance) viewModel.onEvent(ChatEvent.SetSpeaking(false))
            tts = null
            ttsReady = false
            manualSpeakingMessageId = null
            manualTtsLoadingMessageId = null
            pendingSpeakMessageId = null
            pendingSpeakText = null
        }
    }

    // ---- Voice input (STT): tap to dictate into the draft ----
    val speechRecognizerAvailable = remember(context) { SpeechRecognizer.isRecognitionAvailable(context) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val meter = remember { DictationMeter() }
    var levels by remember { mutableStateOf(DictationLevels()) }
    val voiceRmsDb by remember { derivedStateOf { levels.rmsDb } }
    val voiceSpectrum by remember { derivedStateOf { levels.spectrum } }
    var isVoiceProcessing by remember { mutableStateOf(false) }

    fun resetMeter() {
        meter.reset()
        levels = DictationLevels()
    }

    fun clearDictation(cancel: Boolean = false) {
        val recognizer = speechRecognizer
        speechRecognizer = null // Ignore late callbacks before destroying the old session.
        resetMeter()
        isVoiceProcessing = false
        if (cancel) runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        viewModel.onEvent(ChatEvent.SetListening(false))
    }

    fun finishDictation() {
        val recognizer = speechRecognizer ?: return
        if (isVoiceProcessing) return
        resetMeter()
        isVoiceProcessing = true
        viewModel.onEvent(ChatEvent.SetListening(false))
        // Finalize recognition so onResults can deliver the transcript.
        runCatching { recognizer.stopListening() }.onFailure {
            clearDictation(cancel = true)
            copyScope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.chat_voice_input_error)) }
        }
    }

    DisposableEffect(
        context, uiState.activeChatId, uiState.model, uiState.canSend, uiState.voiceModeActive, showModelPicker
    ) {
        onDispose {
            if (speechRecognizer != null) clearDictation(cancel = true)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        // Permission prompts may pause the host before a recognizer exists.
        if (speechRecognizer != null) clearDictation(cancel = true)
    }

    LaunchedEffect(speechRecognizer, isVoiceProcessing) {
        val recognizer = speechRecognizer ?: return@LaunchedEffect
        if (isVoiceProcessing) {
            // A broken provider must not leave the composer waiting indefinitely.
            delay(15_000)
            if (speechRecognizer === recognizer && isVoiceProcessing) {
                clearDictation(cancel = true)
                copyScope.launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_voice_input_error))
                }
            }
        } else {
            // Some providers stop emitting PCM but continue to report RMS.
            while (speechRecognizer === recognizer && !isVoiceProcessing) {
                delay(100)
                levels = meter.read(SystemClock.elapsedRealtime())
            }
        }
    }

    fun startDictation() {
        if (!speechRecognizerAvailable) {
            copyScope.launch {
                snackbarHostState.showSnackbar(resources.getString(R.string.chat_voice_input_unavailable))
            }
            return
        }
        if (!uiState.canSend || uiState.voiceModeActive || showModelPicker) return
        if (speechRecognizer != null || isVoiceProcessing) return

        // Stop any ongoing TTS so the mic doesn't pick it up.
        stopSpeaking()

        val recognizer = runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrElse {
            copyScope.launch {
                snackbarHostState.showSnackbar(resources.getString(R.string.chat_voice_input_unavailable))
            }
            return
        }
        speechRecognizer = recognizer
        resetMeter()
        isVoiceProcessing = false
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (speechRecognizer === recognizer && !isVoiceProcessing) viewModel.onEvent(ChatEvent.SetListening(true))
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                if (speechRecognizer !== recognizer || isVoiceProcessing) return
                val now = SystemClock.elapsedRealtime()
                meter.onRms(rmsdB, now)
                levels = meter.read(now)
            }
            override fun onBufferReceived(buffer: ByteArray?) {
                if (speechRecognizer !== recognizer || isVoiceProcessing) return
                val now = SystemClock.elapsedRealtime()
                meter.onPcm(buffer, now)
                levels = meter.read(now)
            }
            override fun onEndOfSpeech() {
                if (speechRecognizer !== recognizer) return
                resetMeter()
                isVoiceProcessing = true
                viewModel.onEvent(ChatEvent.SetListening(false))
            }

            override fun onError(error: Int) {
                if (speechRecognizer !== recognizer) return
                clearDictation()
                copyScope.launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_voice_input_error))
                }
            }

            override fun onResults(results: Bundle?) {
                if (speechRecognizer !== recognizer) return
                clearDictation()
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = matches?.firstOrNull()?.trim().orEmpty()
                draft.value = draft.value.withDictation(transcript)
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching {
            recognizer.setRecognitionListener(listener)
            recognizer.startListening(intent)
            if (speechRecognizer === recognizer && !isVoiceProcessing) {
                viewModel.onEvent(ChatEvent.SetListening(true))
            }
        }.onFailure {
            clearDictation(cancel = true)
            copyScope.launch {
                snackbarHostState.showSnackbar(resources.getString(R.string.chat_voice_input_unavailable))
            }
        }
    }

    val onStartDictation = rememberMicPermission(::startDictation)

    LaunchedEffect(uiState.error, uiState.voiceModeActive) {
        if (uiState.voiceModeActive) return@LaunchedEffect
        uiState.error?.let {
            val pressed = snackbarHostState.showSnackbar(it.message, actionLabel = it.actionLabel)
            if (pressed == SnackbarResult.ActionPerformed) onBrowseModels()
            viewModel.onEvent(ChatEvent.DismissError)
        }
    }

    // Include the IME inset so the Scaffold's content padding shrinks when
    // the keyboard opens — the message list then ends exactly at the input
    // bar and never slides under the keyboard.
    val safeDrawing = WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        .union(bottomBarInsets)
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.ime)

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    // Behind the whole screen, so it also shows around the message box and does not move with the keyboard.
    if (showsChatWallpaper(uiState.hasDownloadedModels, uiState.model, uiState.shownMessages.isNotEmpty())) {
        val custom = customWallpaper
        if (custom != null) {
            CustomChatWallpaperLayer(custom, Modifier.matchParentSize())
        } else {
            ChatWallpaperLayer(
                wallpaper = chatWallpaper,
                baseColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.matchParentSize()
            )
        }
    }
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = safeDrawing,
        topBar = {
            ChatRoomHeader(
                state = uiState,
                searching = webSearchQuery != null,
                onBack = onBack,
                onInsights = { showInsights = true },
                onSettings = { viewModel.onEvent(ChatEvent.OpenInferenceSettings) },
                onActivity = { showActivity = true },
                transcribing = isVoiceProcessing
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        // NOTE: IME insets are already part of `safeDrawing` (Scaffold's
        // contentWindowInsets), so `padding` shrinks the content when the
        // keyboard opens. No extra imePadding here — that would double-pad
        // and push the input bar up over the app bar.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                when {
                    !uiState.hasDownloadedModels ->
                        ChatRoomEmpty(
                            title = stringResource(R.string.chat_room_no_models_title),
                            body = stringResource(R.string.chat_room_no_models_body),
                            mood = TinyMood.SLEEPY,
                            actionLabel = stringResource(R.string.games_browse_models),
                            onAction = onBrowseModels
                        )
                    !uiState.serverControlsModel && uiState.model is ModelChipState.NotSelected ->
                        ChatRoomEmpty(
                            title = stringResource(R.string.chat_room_pick_model_title),
                            body = stringResource(R.string.chat_room_pick_model_body),
                            mood = TinyMood.CURIOUS,
                            actionLabel = stringResource(R.string.chat_room_choose),
                            onAction = chooseModel
                        )
                    uiState.shownMessages.isEmpty() -> ChatStarters(uiState.documents.isNotEmpty() || uiState.draftDocuments.isNotEmpty(), uiState.modelLoadProgress != null, onSelect = draft::insertStarter)
                    else -> MessageListRoom(
                        uiState = uiState,
                        onEvent = viewModel::onEvent,
                        onCopied = {
                            copyScope.launch { snackbarHostState.showSnackbar(copiedToClipboardMessage) }
                        },
                        onSpeakMessage = { id, text -> speakMessageText(id, text) },
                        onStopSpeaking = { stopSpeaking() },
                        manualTtsLoadingMessageId = manualTtsLoadingMessageId,
                        manualSpeakingMessageId = manualSpeakingMessageId
                    )
                }
            }

            ChatInputBar(
                draft = draft,
                generation = uiState.generation,
                isCompacting = uiState.isCompacting,
                canSend = uiState.canSend,
                isModelReady = uiState.isModelReady,
                validateContext = viewModel::validateDraftContext,
                onSend = { _, _ -> },
                onSubmit = { text, uri ->
                    if (speechRecognizer != null) clearDictation(cancel = true)
                    viewModel.sendFromComposer(text, uri?.toString())
                },
                returnedDraft = uiState.returnedDraft,
                onDraftReturned = viewModel::draftReturned,
                onStop = { viewModel.onEvent(ChatEvent.CancelGeneration) },
                webSearchAvailable = uiState.webSearchAvailable,
                webSearchEnabled = uiState.webSearchEnabled,
                onToggleWebSearch = { viewModel.onEvent(ChatEvent.ToggleWebSearch(it)) },
                activeTools = uiState.activeToolCount,
                onOpenTools = onOpenTools,
                supportsVision = uiState.isVisionModel,
                isListening = speechRecognizer != null && uiState.isListening,
                isVoiceProcessing = isVoiceProcessing,
                voiceRmsDb = voiceRmsDb,
                voiceSpectrum = voiceSpectrum,
                model = uiState.model,
                onChooseModel = chooseModel,
                modelPickerLocked = uiState.serverControlsModel,
                onOpenVoiceMode = {
                    clearDictation(cancel = true)
                    stopSpeaking()
                    onVoiceMode()
                },
                generatedAttachment = generatedAttachment,
                onGeneratedAttachmentConsumed = { generatedAttachment = null },
                onOpenImageStudio = onImageStudio?.let { open ->
                    {
                        if (!openingStudio) {
                            clearDictation(cancel = true)
                            stopSpeaking()
                            openingStudio = true
                            copyScope.launch {
                                val prepared = try {
                                    viewModel.prepareForImageStudio()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    false
                                } finally {
                                    openingStudio = false
                                }
                                if (prepared) open(activeRoomId != null) else snackbarHostState.showSnackbar(finishChat)
                            }
                        }
                    }
                },
                onUseAppBackground = if (customWallpaper != null && activeRoomId != null && handoff != null) {
                    {
                        copyScope.launch {
                            try {
                                handoff.setBackground(activeRoomId, null)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                snackbarHostState.showSnackbar(missingImage)
                            }
                        }
                    }
                } else null,
                documents = uiState.draftDocuments,
                chatDocuments = uiState.documents,
                onRemoveDocument = { viewModel.onEvent(ChatEvent.RemoveDraftDocument(it)) },
                readingDocument = uiState.readingDocument,
                onOpenDocuments = { showDocuments = true },
                replyLanguage = uiState.replyLanguage,
                onOpenReplyLanguage = { showReplyLanguage = true },
                onStartDictation = onStartDictation,
                onFinishDictation = ::finishDictation
            )
        }
    }
    }

    uiState.promptEdit?.let { edit ->
        EditPromptSheet(
            edit = edit,
            documents = uiState.editDocuments,
            reading = uiState.readingDocument,
            supportsVision = uiState.isVisionModel,
            ready = uiState.canSend,
            onAddFile = { pickForEdit.launch(arrayOf("*/*")) },
            onAddPhoto = { pickEditPhoto.launch(TinyConstants.MIME_TYPE_IMAGE_ANY) },
            onRemoveFile = { viewModel.onEvent(ChatEvent.RemoveDraftDocument(it, fromEdit = true)) },
            onRemovePhoto = { viewModel.onEvent(ChatEvent.SetEditPhoto(null)) },
            onAsk = { text, removed -> viewModel.onEvent(ChatEvent.EditMessage(edit.messageId, text, removed, edit.files)) },
            onDismiss = { viewModel.onEvent(ChatEvent.CancelEdit) }
        )
    }

    // Model loading dialog — non-dismissible, removed by ViewModel on completion.
    uiState.modelLoadProgress?.let { progress ->
        ModelLoadingDialog(progress = progress)
    }

    // File-level model picker sheet for selecting a model file mid-chat.
    LaunchedEffect(uiState.serverControlsModel) { if (uiState.serverControlsModel) showModelPicker = false }
    if (showModelPicker && !uiState.serverControlsModel) {
        val activeChip = uiState.model as? ModelChipState.Ready
        ModelFilePickerSheet(
            files = downloadedFiles,
            activeModelId = activeChip?.modelId,
            activeFileName = activeChip?.fileName,
            onSelect = { modelId, fileName ->
                viewModel.onEvent(ChatEvent.SelectModel(modelId, fileName))
                showModelPicker = false
            },
            onDismiss = { showModelPicker = false }
        )
    }

    if (showDocuments) {
        ChatDocumentsSheet(uiState, viewModel::onEvent, onPickFile = { pickDocument.launch(arrayOf("*/*")) },
            onDismiss = { showDocuments = false })
    }

    if (showReplyLanguage) {
        ReplyLanguageSheet(uiState.replyLanguage, onSelect = {
            viewModel.onEvent(ChatEvent.SetReplyLanguage(it))
            showReplyLanguage = false
        }, onDismiss = { showReplyLanguage = false })
    }

    if (showActivity) {
        ChatActivitySheet(state = uiState, onDismiss = { showActivity = false })
    }

    if (showInsights) {
        ChatInsightsSheet(
            state = uiState,
            files = downloadedFiles,
            onCompact = { viewModel.onEvent(ChatEvent.CompactConversation) },
            onDismiss = { showInsights = false }
        )
    }

    // Inference settings sheet.
    if (uiState.showInferenceSettings) {
        InferenceSettingsSheet(
            current = uiState.inferenceSettings,
            defaultThinkingMode = uiState.defaultThinkingMode,
            showThinking = uiState.showThinking,
            onSave = {
                viewModel.onEvent(ChatEvent.UpdateInferenceSettings(it))
                viewModel.onEvent(ChatEvent.CloseInferenceSettings)
            },
            onDismiss = { viewModel.onEvent(ChatEvent.CloseInferenceSettings) }
        )
    }
}

@Composable
private fun ChatRoomEmpty(
    title: String,
    body: String,
    mood: TinyMood,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Tiny(mood, Modifier.size(148.dp))
            Spacer(modifier = Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(12.dp))
                androidx.compose.material3.Button(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun MessageListRoom(
    uiState: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    onCopied: () -> Unit,
    onSpeakMessage: (String, String) -> Unit = { _, _ -> },
    onStopSpeaking: () -> Unit = {},
    manualTtsLoadingMessageId: String? = null,
    manualSpeakingMessageId: String? = null
) {
    var showSummary by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val nearBottomOffsetPx = with(LocalDensity.current) { 56.dp.roundToPx() }

    // The list is REVERSED: item 0 renders at the BOTTOM of the viewport and
    // the list grows upward. This is the standard chat layout — the newest
    // message is permanently anchored just above the input bar, on first
    // load and while the keyboard animates open/closed, with no scroll
    // gymnastics required. Older messages scroll up out of view naturally.
    val messages = remember(uiState.messages, uiState.sending) { uiState.shownMessages }
    val reversedMessages = remember(messages) { messages.asReversed() }

    // Follow a streaming reply only while the reader is pinned to the bottom.
    // Scrolling up (even inside the long streaming reply) must not be yanked back.
    val newest = messages.lastOrNull()
    LaunchedEffect(
        messages.size,
        newest?.text?.length,
        newest?.thinking?.length
    ) {
        if (ChatScrollAnchorPolicy.shouldFollowNewest(
                hasMessages = reversedMessages.isNotEmpty(),
                isScrollInProgress = listState.isScrollInProgress,
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                nearBottomOffsetPx = nearBottomOffsetPx
            )
        ) {
            listState.scrollToItem(0)
        }
    }

    // The user's own new message always brings them back to the conversation.
    var previousCount by remember { mutableStateOf(messages.size) }
    LaunchedEffect(messages.size) {
        val count = messages.size
        // Sending adds the user's bubble and the assistant placeholder together.
        val addedIncludesUser = count > previousCount &&
            messages.takeLast(count - previousCount).any { it.isUser }
        if (ChatScrollAnchorPolicy.shouldJumpToNewest(previousCount, count, addedIncludesUser)) {
            listState.scrollToItem(0)
        }
        previousCount = count
    }

    // While the newest reply grows, hold a reader who scrolled up in place.
    LaunchedEffect(listState, nearBottomOffsetPx) {
        var previousSize: Int? = null
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }?.size
        }.collect { size ->
            val last = previousSize
            previousSize = size
            if (size == null || last == null) return@collect
            val atBottom = listState.firstVisibleItemIndex == 0 &&
                listState.firstVisibleItemScrollOffset <= nearBottomOffsetPx
            val delta = ChatScrollAnchorPolicy.growthCompensation(atBottom, last, size)
            if (delta > 0 && listState.firstVisibleItemIndex == 0 && !listState.isScrollInProgress) {
                listState.scrollBy(delta.toFloat())
            }
        }
    }

    val jumpScope = rememberCoroutineScope()
    val hasMessages = reversedMessages.isNotEmpty()
    val showJump by remember(listState, hasMessages, nearBottomOffsetPx) {
        derivedStateOf {
            ChatScrollAnchorPolicy.showJumpToLatest(
                hasMessages,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                nearBottomOffsetPx
            )
        }
    }
    ChatContentWidth { listModifier ->
        Box(listModifier) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                reverseLayout = true,
                // Padding is in VIEWPORT space: `bottom` is next to the input bar.
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(reversedMessages, key = { _, message -> message.id }) { index, message ->
                    MessageBubble(
                        message = message,
                        onRegenerate = if (uiState.canRegenerate(message.id)) {
                            { onEvent(ChatEvent.Regenerate(message.id)) }
                        } else null,
                        onEdit = if (message.isUser && uiState.canSend) {
                            { onEvent(ChatEvent.StartEdit(message.id)) }
                        } else null,
                        documents = uiState.documentsOf(message.id),
                        onCopied = onCopied,
                        onSpeak = if (!message.isUser && !message.isStreaming) {
                            { onSpeakMessage(message.id, message.text) }
                        } else null,
                        onStopSpeak = if (!message.isUser && !message.isStreaming) {
                            { onStopSpeaking() }
                        } else null,
                        isSpeakLoading = manualTtsLoadingMessageId == message.id,
                        isSpeaking = manualSpeakingMessageId == message.id,
                        showThinking = uiState.showThinking,
                        activePhase = if (message.isStreaming) uiState.replyTimeline?.activePhase else null,
                        listState = listState,
                        itemIndex = index
                    )
                }

                // Context-compaction chip — rendered as the LAST item so it appears at
                // the TOP of the reversed list, above the oldest visible message.
                if (uiState.compactedSummary != null) {
                    item(key = "compaction-chip") {
                        CompactionChip(onClick = { showSummary = true })
                    }
                }
            }
            if (showJump) {
                JumpToLatestButton(
                    isWriting = newest?.isStreaming == true,
                    onClick = { jumpScope.launch { listState.animateScrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }

    if (showSummary) {
        uiState.compactedSummary?.let { summary ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showSummary = false },
                title = { Text(stringResource(R.string.chat_room_summarized_conversation)) },
                text = {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showSummary = false }) {
                        Text(stringResource(R.string.common_close))
                    }
                }
            )
        }
    }
}

/** Subtle system chip indicating older messages were compacted into a summary. */
@Composable
private fun CompactionChip(onClick: () -> Unit) {
    androidx.compose.material3.Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.padding(top = 4.dp)
    ) {
        Text(
            text = stringResource(R.string.chat_room_compacted_notice),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

