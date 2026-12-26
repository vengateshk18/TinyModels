package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.feature.chat.components.ReplyLanguageSheet
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.feature.server.serverAwareModelPicker
import com.ai.tinymodels.feature.chat.ChatViewModel
import com.ai.tinymodels.feature.chat.components.InferenceSettingsSheet
import com.ai.tinymodels.feature.chat.components.ModelFilePickerSheet
import com.ai.tinymodels.feature.chat.model.ChatEvent
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.modelLoadingDisplayName
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen voice assistant.
 *
 * Features preinitialized TTS warmup, synchronized speech-to-caption output,
 * vibrant multi-state visualizer, auto-mic reactivation, and entrance guidance.
 */
@Composable
fun VoiceModeScreen(
    onBack: () -> Unit,
    onNavigateToModels: () -> Unit,
    sharedRoom: Boolean = false,
    viewModel: ChatViewModel = hiltViewModel(),
    voices: VoicesViewModel = hiltViewModel()
) {
    KeepVoiceReady(voices)
    val haptics = rememberHaptics()
    val voice by voices.preferences.collectAsStateWithLifecycle()
    val naturalVoices by voices.download.collectAsStateWithLifecycle()
    val spokenLanguage by voices.replyLanguage.collectAsStateWithLifecycle()
    val natural = remember(voice.voiceId, naturalVoices, spokenLanguage) { voices.naturalVoice(voice.voiceId) }
    var showVoicePicker by rememberSaveable { mutableStateOf(false) }
    var showReplyLanguage by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resources = LocalResources.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val webSearchQuery by viewModel.webSearchProgress.collectAsStateWithLifecycle()
    val downloadedFiles by viewModel.downloadedFiles.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)

    val speechRecognizerAvailable = remember(context) {
        SpeechRecognizer.isRecognitionAvailable(context) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
    }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var isListening by remember { mutableStateOf(false) }
    var isVoiceProcessing by remember { mutableStateOf(false) }
    var isStartingSpeech by remember { mutableStateOf(false) }
    var hasStartedOnce by rememberSaveable { mutableStateOf(false) }
    var useDefaultSpeechFor by remember { mutableStateOf<String?>(null) }
    var checkedLocalSpeechFor by remember { mutableStateOf<String?>(null) }
    var platformSpeech by remember { mutableStateOf(false) }
    val phoneSpeechLocale = android.content.res.Resources.getSystem().configuration.locales[0] ?: Locale.ENGLISH
    val speechLanguage = voice.inputLanguage.ifBlank { phoneSpeechLocale.toLanguageTag() }
    var showInputLanguage by rememberSaveable { mutableStateOf(false) }
    var voiceRmsDb by remember { mutableStateOf(0f) }
    var partialTranscript by remember { mutableStateOf("") }
    var pendingUserTranscript by rememberSaveable { mutableStateOf("") }
    var serverVoiceDraft by rememberSaveable { mutableStateOf(false) }
    var voiceDraftBoundary by rememberSaveable { mutableStateOf<String?>(null) }
    var showModelPicker by rememberSaveable { mutableStateOf(false) }
    val chooseModel = serverAwareModelPicker(uiState.serverControlsModel) { showModelPicker = true }
    var showVoiceSettings by rememberSaveable { mutableStateOf(false) }
    var showVoiceInference by rememberSaveable { mutableStateOf(false) }
    val voiceConfigurationOpen = showVoiceSettings || showVoiceInference || showModelPicker || showVoicePicker || showReplyLanguage || showInputLanguage
    var showLeaveDialog by rememberSaveable { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var hasRoomVoiceTurn by rememberSaveable { mutableStateOf(false) }
    var roomHistoryBoundaryId by rememberSaveable { mutableStateOf<String?>(null) }

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsUnavailable by remember { mutableStateOf(false) }
    var audioPending by remember { mutableStateOf(false) }
    var inputError by remember { mutableStateOf(false) }
    var activeSpokenChunk by remember { mutableStateOf("") }
    var spokenChunks by remember { mutableStateOf(emptyList<String>()) }
    var speakerAmplitude by remember { mutableStateOf<Float?>(null) }
    var speakerWaveform by remember { mutableStateOf(emptyList<Float>()) }
    var autoListenPending by remember { mutableStateOf(false) }
    var ttsMessageId by remember { mutableStateOf<String?>(null) }
    var currentTtsPlaybackMessageId by remember { mutableStateOf<String?>(null) }
    var savedTtsMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    var savedTtsConsumedOffset by rememberSaveable { mutableIntStateOf(0) }
    var spokenMessageIds by rememberSaveable(
        stateSaver = listSaver<List<String>, String>(
            save = { it },
            restore = { it }
        )
    ) { mutableStateOf(emptyList()) }

    val chunker = remember { SpeechTextChunker() }
    val speechFilter = remember { SpeechTextFilter() }
    val ttsPlayback = remember { VoiceTtsPlaybackQueue() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val isGenerating = uiState.generation == GenerationState.GENERATING
    val isModelReady = uiState.isModelReady
    val isSpeaking = uiState.isSpeaking
    val responseActive = isSpeaking || audioPending

    LaunchedEffect(natural, isModelReady) {
        if (natural != null && isModelReady) voices.warmSelectedVoice()
    }

    var handedOverFor by remember { mutableStateOf<String?>(null) }
    var firstTextFor by remember { mutableStateOf<String?>(null) }
    var firstPlaybackFor by remember { mutableStateOf<String?>(null) }
    val timedAudio = remember { mutableSetOf<String>() }
    fun logFirstAudioReady(messageId: String) {
        if (timedAudio.add(messageId)) {
            TinyLog.i("VoiceMode", "First speech audio ready at ${android.os.SystemClock.elapsedRealtime()} ms")
        }
    }

    fun clearSubmittedTranscript() {
        pendingUserTranscript = ""
        serverVoiceDraft = false
        voiceDraftBoundary = null
    }
    fun submitSpokenPrompt(transcript: String, historyTail: String?) {
        viewModel.sendFromComposer(transcript, null) {
            if (pendingUserTranscript == transcript) clearSubmittedTranscript()
        }
        if (sharedRoom && !hasRoomVoiceTurn &&
            viewModel.uiState.value.generation == GenerationState.GENERATING
        ) {
            // A prior text reply must never be spoken just because the room entered Voice Mode.
            roomHistoryBoundaryId = historyTail
            hasRoomVoiceTurn = true
        }
    }

    val micEnabled = VoiceModePolicy.micEnabled(
        isModelReady = isModelReady,
        isGenerating = isGenerating,
        isListening = isListening,
        isVoiceProcessing = isVoiceProcessing,
        isStarting = isStartingSpeech
    ) && speechRecognizerAvailable

    val visualState = remember(isModelReady, isListening, isVoiceProcessing, isGenerating, isSpeaking, audioPending) {
        VoiceStateResolver.resolveState(
            isModelReady = isModelReady,
            isListening = isListening,
            isVoiceProcessing = isVoiceProcessing,
            isGenerating = isGenerating || audioPending,
            isSpeaking = isSpeaking
        )
    }

    val amplitudeTarget = if (isListening) {
        VoiceModePolicy.amplitudeFraction(voiceRmsDb)
    } else {
        0f
    }
    val amplitude by animateFloatAsState(
        targetValue = amplitudeTarget,
        animationSpec = tween(durationMillis = 110, easing = LinearEasing),
        label = "voiceAmplitude"
    )

    val wavePhase by rememberInfiniteTransition(label = "wavePhase").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhaseValue"
    )

    val visualAmplitude = remember(amplitude, wavePhase, visualState, speakerAmplitude) {
        VoiceModePolicy.outputAmplitude(
            micAmplitude = amplitude,
            phase = wavePhase,
            isListening = isListening,
            isSpeaking = isSpeaking,
            isGenerating = isGenerating,
            speakerAmplitude = speakerAmplitude
        )
    }

    fun showSnackbar(message: String) {
        snackbarScope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun startListening(retrying: Boolean = false) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (!speechRecognizerAvailable) {
            showSnackbar(resources.getString(R.string.voice_mode_unavailable))
            return
        }
        if (leaving || voiceConfigurationOpen || !isModelReady ||
            isGenerating || responseActive || isListening || isVoiceProcessing || isStartingSpeech
        ) return
        inputError = false
        autoListenPending = false
        hasStartedOnce = true
        voices.stop()
        runCatching { tts?.stop() }
        ttsPlayback.stop()
        viewModel.onEvent(ChatEvent.SetSpeaking(false))

        // Do not claim to be listening until the recognizer says it is ready.
        // Showing "Listening" during a failed service bind was the reason the
        // mic looked active while hearing nothing.
        isStartingSpeech = true
        isListening = false
        isVoiceProcessing = false
        voiceRmsDb = 0f
        partialTranscript = ""
        clearSubmittedTranscript()
        spokenChunks = emptyList()
        speakerAmplitude = null
        speakerWaveform = emptyList()

        runCatching { speechRecognizer?.destroy() }
        val canUseLocal = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            useDefaultSpeechFor != speechLanguage && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val localRecognizer = if (canUseLocal) runCatching {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        }.getOrNull() else null
        val local = localRecognizer != null
        val recognizer = localRecognizer ?: runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        speechRecognizer = recognizer
        platformSpeech = recognizer != null && !local
        if (recognizer == null) {
            isStartingSpeech = false
            isListening = false
            isVoiceProcessing = false
            viewModel.onEvent(ChatEvent.SetListening(false))
            showSnackbar(resources.getString(R.string.voice_mode_unavailable))
            return
        }
        fun disposeRecognizer() {
            if (speechRecognizer === recognizer) speechRecognizer = null
            runCatching { recognizer.destroy() }
        }

        fun recoverUsingDefault() {
            useDefaultSpeechFor = speechLanguage
            disposeRecognizer()
            isStartingSpeech = false
            startListening(retrying = true)
        }

        fun handleRecognitionError(error: Int) {
            if (speechRecognizer !== recognizer || (!isStartingSpeech && !isListening && !isVoiceProcessing)) return
            TinyLog.i("VoiceMode", "Recognition error=$error")
            isStartingSpeech = false
            isListening = false
            isVoiceProcessing = false
            voiceRmsDb = 0f
            partialTranscript = ""
            speechFilter.reset()
            viewModel.onEvent(ChatEvent.SetListening(false))
            val action = SpeechInputPolicy.errorAction(error)
            if (local && action == SpeechInputAction.LANGUAGE) useDefaultSpeechFor = speechLanguage
            disposeRecognizer()
            if (SpeechInputPolicy.retry(error, local, retrying)) {
                isStartingSpeech = true
                snackbarScope.launch {
                    delay(350)
                    if (isStartingSpeech && speechRecognizer == null) {
                        isStartingSpeech = false
                        startListening(retrying = true)
                    }
                }
                return
            }
            inputError = true
            if (action == SpeechInputAction.LANGUAGE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val language = Locale.forLanguageTag(speechLanguage).getDisplayName(Locale.getDefault())
                snackbarScope.launch {
                    val result = snackbarHostState.showSnackbar(
                        resources.getString(R.string.voice_speech_language_error, language),
                        actionLabel = resources.getString(R.string.home_step_download_title)
                    )
                    if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                        val helper = runCatching {
                            if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
                                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                            else SpeechRecognizer.createSpeechRecognizer(context)
                        }.getOrNull()
                        if (helper != null) {
                            runCatching { helper.triggerModelDownload(speechRecognitionIntent(speechLanguage)) }
                                .onSuccess { useDefaultSpeechFor = null; checkedLocalSpeechFor = null }
                            mainHandler.postDelayed({ runCatching { helper.destroy() } }, 750L)
                        }
                    }
                }
            } else if (action == SpeechInputAction.LANGUAGE) {
                val language = Locale.forLanguageTag(speechLanguage).getDisplayName(Locale.getDefault())
                showSnackbar(resources.getString(R.string.voice_speech_language_error, language))
            } else showSnackbar(resources.getString(when (action) {
                SpeechInputAction.NO_SPEECH -> R.string.voice_speech_no_match
                SpeechInputAction.NETWORK -> R.string.voice_speech_network
                SpeechInputAction.AUDIO -> R.string.voice_speech_audio
                SpeechInputAction.PERMISSION -> R.string.voice_mode_permission_denied
                SpeechInputAction.LANGUAGE, SpeechInputAction.UNAVAILABLE -> R.string.voice_mode_unavailable
            }))
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (speechRecognizer !== recognizer || (!isStartingSpeech && !isListening)) return
                isStartingSpeech = false
                isListening = true
                partialTranscript = ""
                viewModel.onEvent(ChatEvent.SetListening(true))
            }

            override fun onBeginningOfSpeech() {
                if (speechRecognizer !== recognizer || (!isStartingSpeech && !isListening)) return
                isStartingSpeech = false
                isListening = true
                viewModel.onEvent(ChatEvent.SetListening(true))
            }

            override fun onRmsChanged(rmsdB: Float) { if (speechRecognizer === recognizer) voiceRmsDb = rmsdB }
            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                if (speechRecognizer !== recognizer) return
                TinyLog.i("VoiceMode", "Speech ended at ${android.os.SystemClock.elapsedRealtime()} ms")
                voiceRmsDb = 0f
                if (isListening) {
                    isListening = false
                    isVoiceProcessing = true
                    viewModel.onEvent(ChatEvent.SetListening(false))
                }
            }

            override fun onError(error: Int) = handleRecognitionError(error)

            override fun onResults(results: Bundle?) {
                if (speechRecognizer !== recognizer || leaving || (!isStartingSpeech && !isListening && !isVoiceProcessing)) return
                isStartingSpeech = false
                isListening = false
                voiceRmsDb = 0f
                partialTranscript = ""
                viewModel.onEvent(ChatEvent.SetListening(false))
                TinyLog.i("VoiceMode", "Transcript ready at ${android.os.SystemClock.elapsedRealtime()} ms")
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = VoiceModePolicy.normalizeTranscript(matches?.firstOrNull().orEmpty())
                if (transcript.isNotEmpty()) {
                    // Keep the final transcript visible while the server queues this turn.
                    // The ViewModel acknowledges it only after the prompt is saved.
                    pendingUserTranscript = transcript
                    isVoiceProcessing = true
                    chunker.reset()
                    speechFilter.reset()
                    spokenChunks = emptyList()
                    speakerAmplitude = null
                    speakerWaveform = emptyList()
                    val historyTail = viewModel.uiState.value.messages.lastOrNull()?.id
                    serverVoiceDraft = viewModel.uiState.value.serverControlsModel
                    voiceDraftBoundary = historyTail
                    submitSpokenPrompt(transcript, historyTail)
                } else {
                    isVoiceProcessing = false
                    pendingUserTranscript = ""
                    inputError = true
                    showSnackbar(resources.getString(R.string.voice_speech_no_match))
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (speechRecognizer !== recognizer || !isListening) return
                partialTranscript = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = speechRecognitionIntent(speechLanguage)
        fun listen() {
            if (speechRecognizer !== recognizer || !isStartingSpeech) return
            runCatching { recognizer.startListening(intent) }
                .onFailure { handleRecognitionError(SpeechRecognizer.ERROR_CLIENT) }
        }
        if (local && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkedLocalSpeechFor != speechLanguage) {
            runCatching {
                recognizer.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        if (speechRecognizer !== recognizer || !isStartingSpeech) return
                        if (SpeechInputPolicy.installed(speechLanguage, support.installedOnDeviceLanguages)) {
                            checkedLocalSpeechFor = speechLanguage
                            listen()
                        } else recoverUsingDefault()
                    }
                    override fun onError(errorCode: Int) {
                        if (speechRecognizer === recognizer && isStartingSpeech) recoverUsingDefault()
                    }
                })
            }.onFailure { recoverUsingDefault() }
        } else listen()
    }

    fun cancelSpeechStart() {
        isStartingSpeech = false
        isListening = false
        voiceRmsDb = 0f
        partialTranscript = ""
        if (pendingUserTranscript.isBlank()) isVoiceProcessing = false
        val recognizer = speechRecognizer
        speechRecognizer = null
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        viewModel.onEvent(ChatEvent.SetListening(false))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (isStartingSpeech || isListening || isVoiceProcessing && pendingUserTranscript.isBlank()) {
            cancelSpeechStart()
        }
        autoListenPending = false
    }

    val requestMicPermission = rememberMicPermission { startListening() }
    fun requestVoice() {
        if (!leaving && !voiceConfigurationOpen) requestMicPermission()
    }

    // TTS engine initialization for file synthesis.
    LaunchedEffect(Unit) {
        val engine = runCatching {
            TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                } else {
                    ttsUnavailable = true
                }
            }
        }.getOrNull()

        if (engine == null) {
            ttsUnavailable = true
            return@LaunchedEffect
        }

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onRangeStart(
                utteranceId: String?,
                start: Int,
                end: Int,
                frame: Int
            ) = Unit

            override fun onDone(utteranceId: String?) {
                if (utteranceId == null) return
                mainHandler.post {
                    if (ttsPlayback.markSynthesized(utteranceId)) {
                        logFirstAudioReady(utteranceId.substringBeforeLast('#'))
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == null) return
                mainHandler.post { ttsPlayback.markFailed(utteranceId) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == null) return
                mainHandler.post { ttsPlayback.markFailed(utteranceId) }
            }
        })
        tts = engine
    }

    // Configure attributes and language. Playback itself goes through
    // MediaPlayer, so a Visualizer can read the actual speaker waveform.
    LaunchedEffect(ttsReady, tts, voice, spokenLanguage) {
        val engine = tts ?: return@LaunchedEffect
        if (!ttsReady) return@LaunchedEffect

        runCatching {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        }

        ttsUnavailable = !engine.use(voice, voices.speechLocale())
    }

    LaunchedEffect(ttsUnavailable, natural) {
        if (ttsUnavailable && natural == null) {
            ttsPlayback.stop()
            audioPending = false
            activeSpokenChunk = ""
            spokenChunks = emptyList()
            speakerAmplitude = null
            speakerWaveform = emptyList()
            viewModel.onEvent(ChatEvent.SetSpeaking(false))
        }
    }

    val voiceMessages = remember(uiState.messages, sharedRoom, hasRoomVoiceTurn, roomHistoryBoundaryId) {
        voicePresentationMessages(uiState.messages, sharedRoom, hasRoomVoiceTurn, roomHistoryBoundaryId)
    }
    val latestAssistantMessage = voiceMessages.lastOrNull { !it.isUser }
    val latestAssistantText = latestAssistantMessage?.text.orEmpty()
    val isAssistantStreaming = latestAssistantMessage?.isStreaming == true
    val latestAssistantId by rememberUpdatedState(latestAssistantMessage?.id)
    val latestAssistantStreaming by rememberUpdatedState(isAssistantStreaming)

    // Keep the playback queue's callbacks pointing at the latest Compose state.
    SideEffect {
        // The phone's voices change their own pitch; for natural ones the player does it.
        ttsPlayback.pitch = if (natural == null) 1f else voice.pitch
        ttsPlayback.onClipStart = { messageId, text ->
            if (firstPlaybackFor != messageId) {
                firstPlaybackFor = messageId
                TinyLog.i("VoiceMode", "First speech playback started at ${android.os.SystemClock.elapsedRealtime()} ms")
            }
            currentTtsPlaybackMessageId = messageId
            activeSpokenChunk = text
            spokenChunks = (spokenChunks + text).takeLast(2)
            speakerAmplitude = null
            speakerWaveform = emptyList()
            viewModel.onEvent(ChatEvent.SetSpeaking(true))
        }
        ttsPlayback.onClipCompleted = { messageId, offset ->
            if (savedTtsMessageId == messageId && offset > 0) savedTtsConsumedOffset = offset
        }
        ttsPlayback.onWaveform = { bars, amplitude ->
            speakerWaveform = bars
            speakerAmplitude = amplitude
        }
        ttsPlayback.onAllFinished = {
            audioPending = false
            val finishedId = currentTtsPlaybackMessageId
            currentTtsPlaybackMessageId = null
            activeSpokenChunk = ""
            speakerAmplitude = null
            speakerWaveform = emptyList()
            // Only mark the message as fully spoken once the assistant turn is
            // complete. Mid-stream queue drains must not block later chunks.
            if (finishedId != null && finishedId !in spokenMessageIds &&
                VoiceModePolicy.replySpoken(finishedId, latestAssistantId, latestAssistantStreaming, handedOverFor)
            ) {
                spokenMessageIds = (spokenMessageIds + finishedId).distinct().takeLast(20)
                savedTtsMessageId = finishedId
                savedTtsConsumedOffset = latestAssistantText.length
                autoListenPending = true
            }
            viewModel.onEvent(ChatEvent.SetSpeaking(false))
        }
        ttsPlayback.onPlaybackError = {
            showSnackbar(resources.getString(R.string.voice_mode_tts_unavailable))
        }
    }

    // Auto-listen only after the user has opened the mic once. Entering the
    // screen or finishing model loading must never start capture by itself.
    LaunchedEffect(isGenerating, responseActive, autoListenPending, hasStartedOnce, voiceConfigurationOpen) {
        val turnJustFinished = !leaving && !voiceConfigurationOpen && !isGenerating && !responseActive && autoListenPending
        if (VoiceStateResolver.shouldAutoListen(
                isModelReady = isModelReady,
                micAvailable = speechRecognizerAvailable,
                turnJustFinished = turnJustFinished,
                hasStartedOnce = hasStartedOnce
            )
        ) {
            autoListenPending = false
            if (context.hasMicPermission()) startListening()
        }
    }

    // A recognizer that never reaches onReadyForSpeech must not leave the UI
    // stuck on "Listening". Drop back to idle so the user can tap again.
    LaunchedEffect(isStartingSpeech) {
        if (!isStartingSpeech) return@LaunchedEffect
        delay(VoiceModePolicy.micStartTimeoutMillis())
        if (isStartingSpeech) {
            cancelSpeechStart()
            inputError = true
            showSnackbar(resources.getString(R.string.voice_speech_no_match))
        }
    }

    // If speech ends but the recognizer never returns a final transcript,
    // unlock the mic instead of leaving the user on a permanent \"thinking\".
    LaunchedEffect(isVoiceProcessing, isListening, pendingUserTranscript) {
        if (!isVoiceProcessing || isListening || pendingUserTranscript.isNotBlank()) {
            return@LaunchedEffect
        }
        delay(VoiceModePolicy.recognitionResultTimeoutMillis())
        if (isVoiceProcessing && !isListening && pendingUserTranscript.isBlank()) {
            isVoiceProcessing = false
            partialTranscript = ""
            inputError = true
            speechFilter.reset()
            showSnackbar(resources.getString(R.string.voice_speech_no_match))
        }
    }

    // A recognizer or player cannot survive recreation, but a transcript that
    // was already handed to ChatViewModel can. Keep the mic locked until the
    // generation transition arrives.
    LaunchedEffect(Unit) {
        if (VoiceModePolicy.shouldResumePendingProcessing(pendingUserTranscript, isGenerating)) {
            isVoiceProcessing = true
        }
    }

    // A server turn enters GENERATING while it may still only be queued. Retire the
    // local transcript only when the matching user row and streaming reply actually exist.
    LaunchedEffect(isGenerating, uiState.streamingMessageId) {
        if (isGenerating) {
            isVoiceProcessing = false
            if (!serverVoiceDraft || uiState.streamingMessageId != null) clearSubmittedTranscript()
        }
    }

    LaunchedEffect(pendingUserTranscript, isGenerating, uiState.error) {
        val transcript = pendingUserTranscript
        if (transcript.isBlank() || isGenerating) return@LaunchedEffect
        // Rejections and server shutdown are terminal, not a slow speech-recognition callback.
        if (!serverVoiceDraft) delay(VoiceModePolicy.turnSubmitTimeoutMillis())
        val latest = viewModel.uiState.value
        if (latest.generation != GenerationState.IDLE || pendingUserTranscript != transcript) return@LaunchedEffect
        isVoiceProcessing = false
        speechFilter.reset()
        if (serverVoiceDraft) {
            // A quick completed turn can finish between two frames: no retry for a delivered prompt.
            val messages = viewModel.uiState.value.messages
            val boundary = voiceDraftBoundary?.let { id -> messages.indexOfFirst { it.id == id } } ?: -1
            if (messages.drop(boundary + 1).none { it.isUser && it.text == transcript }) {
                val action = snackbarHostState.showSnackbar(
                    message = latest.error?.message
                        ?: resources.getString(R.string.chat_error_couldnt_start_conversation_retry),
                    actionLabel = resources.getString(R.string.common_retry),
                    withDismissAction = true,
                )
                if (action == androidx.compose.material3.SnackbarResult.ActionPerformed &&
                    !leaving && pendingUserTranscript == transcript && viewModel.uiState.value.canSend
                ) {
                    voiceDraftBoundary = viewModel.uiState.value.messages.lastOrNull()?.id
                    submitSpokenPrompt(transcript, voiceDraftBoundary)
                    return@LaunchedEffect
                }
            }
            if (latest.error != null && viewModel.uiState.value.error === latest.error) {
                viewModel.onEvent(ChatEvent.DismissError)
            }
        } else {
            showSnackbar(resources.getString(R.string.chat_error_couldnt_start_conversation_retry))
        }
        if (pendingUserTranscript == transcript) clearSubmittedTranscript()
    }

    LaunchedEffect(uiState.error) {
        val error = uiState.error ?: return@LaunchedEffect
        // The undelivered speech path above shows the exact error with Retry.
        if (serverVoiceDraft && pendingUserTranscript.isNotBlank()) return@LaunchedEffect
        snackbarHostState.showSnackbar(error.message)
        if (viewModel.uiState.value.error === error) viewModel.onEvent(ChatEvent.DismissError)
    }

    fun synthesizeChunk(
        engine: TextToSpeech?,
        messageId: String,
        chunk: String,
        completedOffset: Int
    ) {
        val utteranceId = "$messageId#${System.nanoTime()}"
        ttsPlayback.enqueue(utteranceId, messageId, chunk, completedOffset)
        audioPending = true
        fun askPhone() {
            val file = runCatching { File.createTempFile("voice_tts_", ".wav", context.cacheDir) }.getOrNull()
            if (file == null) {
                ttsPlayback.markFailed(utteranceId)
                return
            }
            if (!ttsPlayback.attachFile(utteranceId, file)) return
            val result = runCatching {
                engine?.synthesizeToFile(chunk, Bundle(), file, utteranceId)
            }.getOrNull() ?: TextToSpeech.ERROR
            if (result != TextToSpeech.SUCCESS) ttsPlayback.markFailed(utteranceId)
        }
        if (natural == null) askPhone()
        else voices.synthesize(natural, chunk) { wav ->
            if (wav == null) askPhone()
            else if (ttsPlayback.markSynthesized(utteranceId, wav)) logFirstAudioReady(messageId)
        }
    }

    // A new assistant message starts a fresh speech stream. On recreation,
    // restore the chunker offset for a partially spoken message so TTS continues
    // instead of stopping or replaying from the beginning.
    LaunchedEffect(latestAssistantMessage?.id) {
        val id = latestAssistantMessage?.id
        if (id != ttsMessageId) {
            ttsMessageId = id
            chunker.reset()
            speechFilter.reset()
            activeSpokenChunk = ""
            spokenChunks = emptyList()
            speakerAmplitude = null
            speakerWaveform = emptyList()
            if (id != null && id == savedTtsMessageId && id !in spokenMessageIds) {
                chunker.restore(savedTtsConsumedOffset)
                val restoreOffset = savedTtsConsumedOffset.coerceAtMost(latestAssistantText.length)
                if (restoreOffset > 0) {
                    speechFilter.filter(latestAssistantText.substring(0, restoreOffset))
                }
            } else if (id != savedTtsMessageId) {
                savedTtsMessageId = id
                savedTtsConsumedOffset = 0
            }
        }
    }

    // Live sentence-by-sentence TTS streaming. The chunker works on the raw
    // cumulative text (stable offsets); each emitted chunk is converted to
    // plain text and synthesized for playback. Only completed audio advances
    // the saved checkpoint, so recreation can replay the interrupted piece.
    LaunchedEffect(latestAssistantMessage?.id, latestAssistantText, isAssistantStreaming, ttsReady, ttsUnavailable, natural, showVoicePicker) {
        if (leaving || showVoicePicker) return@LaunchedEffect
        val engine = tts?.takeIf { ttsReady && !ttsUnavailable }
        if (engine == null && natural == null) return@LaunchedEffect
        val message = latestAssistantMessage ?: return@LaunchedEffect
        if (!VoiceModePolicy.shouldSynthesizeMessage(message.id, spokenMessageIds.toSet())) {
            return@LaunchedEffect
        }

        if (firstTextFor != message.id && latestAssistantText.isNotBlank()) {
            firstTextFor = message.id
            timedAudio.clear()
            TinyLog.i("VoiceMode", "First assistant text at ${android.os.SystemClock.elapsedRealtime()} ms")
        }

        val chunks = if (isAssistantStreaming) chunker.consumeWithOffsets(latestAssistantText) else {
            listOfNotNull(chunker.flush(latestAssistantText)?.let {
                SpeechTextChunker.SpeechChunk(it, latestAssistantText.length)
            })
        }
        for ((raw, offset) in chunks) {
            val pieces = VoiceModePolicy.speechChunks(speechFilter.filter(raw), VoiceModePolicy.MAX_SPOKEN_PIECE_CHARS)
            pieces.forEachIndexed { index, piece ->
                val checkpoint = if (index == pieces.lastIndex) offset else 0
                synthesizeChunk(engine, message.id, piece, checkpoint)
            }
        }
        if (!isAssistantStreaming) handedOverFor = message.id
        if (!isAssistantStreaming && !ttsPlayback.hasPending && message.id !in spokenMessageIds) {
            autoListenPending = savedTtsConsumedOffset > 0
            savedTtsConsumedOffset = latestAssistantText.length
            spokenMessageIds = (spokenMessageIds + message.id).distinct().takeLast(20)
        }
    }

    fun stopSpeaking() {
        autoListenPending = false
        audioPending = false
        currentTtsPlaybackMessageId = null
        activeSpokenChunk = ""
        spokenChunks = emptyList()
        speakerAmplitude = null
        speakerWaveform = emptyList()
        voices.stop()
        ttsPlayback.stop()
        runCatching { tts?.stop() }
        viewModel.onEvent(ChatEvent.SetSpeaking(false))
    }

    fun leaveVoice(cancelStandaloneReply: Boolean = false) {
        if (leaving) return
        leaving = true
        showLeaveDialog = false
        isVoiceProcessing = false
        cancelSpeechStart()
        stopSpeaking()
        if (!sharedRoom && cancelStandaloneReply &&
            viewModel.uiState.value.generation == GenerationState.GENERATING
        ) {
            viewModel.onEvent(ChatEvent.CancelGeneration)
        }
        viewModel.onEvent(ChatEvent.SetVoiceMode(active = false, sharedRoom = sharedRoom))
        // In a room, a reply in progress keeps streaming as text after the screen closes.
        onBack()
    }

    fun requestQuit() {
        val latest = viewModel.uiState.value
        if (!sharedRoom && (latest.generation == GenerationState.GENERATING || responseActive)) {
            showLeaveDialog = true
        } else leaveVoice()
    }

    fun confirmLeave() = leaveVoice(cancelStandaloneReply = true)

    BackHandler(enabled = !showLeaveDialog && !voiceConfigurationOpen, onBack = ::requestQuit)

    DisposableEffect(viewModel, sharedRoom) {
        viewModel.onEvent(ChatEvent.SetVoiceMode(active = true, sharedRoom = sharedRoom))
        onDispose {
            val changingConfigurations =
                context.findActivity()?.isChangingConfigurations == true
            if (!changingConfigurations && !leaving) {
                if (!sharedRoom) viewModel.onEvent(ChatEvent.CancelGeneration)
                viewModel.onEvent(ChatEvent.SetVoiceMode(active = false, sharedRoom = sharedRoom))
            }
            voices.stop()
            ttsPlayback.release()
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            tts = null
            ttsReady = false
            viewModel.onEvent(ChatEvent.SetSpeaking(false))

            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            isStartingSpeech = false
            isListening = false
            isVoiceProcessing = false
            speechFilter.reset()
            if (!leaving) viewModel.onEvent(ChatEvent.SetListening(false))
        }
    }

    fun stopListeningAndSend() {
        if (isStartingSpeech) {
            cancelSpeechStart()
            return
        }
        if (!isListening && !isVoiceProcessing) return
        isListening = false
        isVoiceProcessing = true
        voiceRmsDb = 0f
        viewModel.onEvent(ChatEvent.SetListening(false))
        runCatching { speechRecognizer?.stopListening() }
    }

    fun onToggleVoice() {
        haptics.tick()
        when (
            VoiceModePolicy.toggleAction(
                isStartingSpeech = isStartingSpeech,
                isSpeaking = responseActive,
                isListening = isListening,
                isGenerating = isGenerating
            )
        ) {
            VoiceToggleAction.CANCEL_SPEECH_START -> cancelSpeechStart()
            VoiceToggleAction.STOP_RESPONSE -> {
                // Silence first: once the message is marked spoken no further
                // chunk (or the tail flushed after cancel) can restart audio.
                spokenMessageIds = VoiceModePolicy
                    .silence(spokenMessageIds.toSet(), latestAssistantId)
                    .toList().takeLast(20)
                clearSubmittedTranscript()
                isVoiceProcessing = false
                stopSpeaking()
                if (viewModel.uiState.value.generation == GenerationState.GENERATING) {
                    viewModel.onEvent(ChatEvent.CancelGeneration)
                }
            }
            VoiceToggleAction.STOP_LISTENING -> stopListeningAndSend()
            VoiceToggleAction.START_LISTENING -> requestVoice()
        }
    }

    val activeChip = uiState.model as? ModelChipState.Ready
    val modelLoading = uiState.model is ModelChipState.Loading || uiState.modelLoadProgress != null
    val configurationBusy = isGenerating || isListening || isStartingSpeech ||
        isVoiceProcessing || responseActive || uiState.isCompacting || modelLoading
    val searchControl = voiceSearchControl(uiState.webSearchAvailable, uiState.webSearchEnabled, configurationBusy)

    // Caption content follows the last two TTS chunks while speaking.
    val activeCaption = remember(
        voiceMessages,
        isListening,
        isVoiceProcessing,
        partialTranscript,
        isGenerating,
        isSpeaking,
        activeSpokenChunk,
        spokenChunks,
        pendingUserTranscript
    ) {
        VoiceCaptionPolicy.synchronizedCaption(
            messages = voiceMessages,
            isListening = isListening,
            partialTranscript = partialTranscript,
            isGenerating = isGenerating,
            isSpeaking = isSpeaking,
            activeSpokenChunk = activeSpokenChunk,
            spokenChunks = spokenChunks,
            pendingUserTranscript = pendingUserTranscript,
            isVoiceProcessing = isVoiceProcessing
        )
    }

    var displayedCaption by remember { mutableStateOf<VoiceCaption?>(null) }
    var captionVisible by remember { mutableStateOf(false) }
    LaunchedEffect(activeCaption) {
        if (activeCaption.isVisible) {
            displayedCaption = activeCaption
            captionVisible = true
        } else if (displayedCaption != null) {
            delay(VoiceCaptionPolicy.captionFadeOutDelayMillis())
            captionVisible = false
        }
    }

    val replyStatus = voiceReplyLabel(uiState, searching = webSearchQuery != null)
    val statusLabel = when {
        replyStatus == R.string.chat_server_queued -> stringResource(replyStatus)
        isStartingSpeech -> null
        isListening -> stringResource(R.string.voice_mode_listening_title)
        isVoiceProcessing && pendingUserTranscript.isBlank() ->
            stringResource(R.string.voice_mode_processing_title)
        isVoiceProcessing -> stringResource(R.string.chat_activity_preparing)
        replyStatus == R.string.insights_searching || replyStatus == R.string.chat_activity_opening ->
            stringResource(replyStatus)
        isSpeaking -> stringResource(R.string.voice_mode_speaking_title)
        audioPending -> stringResource(R.string.voice_preparing_audio)
        isGenerating || uiState.isCompacting -> stringResource(replyStatus ?: R.string.chat_activity_preparing)
        ttsUnavailable && natural == null && !inputError -> stringResource(R.string.voice_mode_tts_unavailable)
        else -> null
    }

    Scaffold(
        containerColor = Color.Transparent,
        // The content column applies the system-bar and cutout insets itself.
        // Leaving the Scaffold default on as well counted the status bar twice,
        // which pushed the model chip far below the camera.
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(safeInsets)
                    .widthIn(max = 840.dp)
                    .align(Alignment.TopCenter)
            ) {
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .padding(top = VoiceModePolicy.CHIP_TOP_PADDING_DP.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.align(Alignment.Center)) {
                        VoiceModelNotchVisibility(!modelLoading) {
                            CompactModelNotch(
                                modelState = uiState.model,
                                onClick = chooseModel,
                                modifier = Modifier.padding(horizontal = 64.dp)
                            )
                        }
                    }
                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp)) {
                        VoiceSettingsButton(
                            webSearchActive = searchControl.checked,
                            enabled = !isListening && !isStartingSpeech && !isVoiceProcessing,
                            onClick = { showVoiceSettings = true }
                        )
                    }
                }
                if (platformSpeech && (isStartingSpeech || isListening || isVoiceProcessing)) {
                    Text(stringResource(R.string.voice_speech_network_notice),
                        Modifier.align(Alignment.CenterHorizontally),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if ((!uiState.hasDownloadedModels || !isModelReady) && !isGenerating && !isSpeaking) {
                    ModelSetupState(
                        hasDownloadedModels = uiState.hasDownloadedModels,
                        isModelLoading = modelLoading,
                        modelError = (uiState.model as? ModelChipState.Error)?.message,
                        onChooseModel = chooseModel,
                        onOpenModels = onNavigateToModels,
                        onQuit = { requestQuit() },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    VoiceAdaptiveBody(
                        visualState = visualState,
                        searching = webSearchQuery != null || replyStatus == R.string.insights_searching || replyStatus == R.string.chat_activity_opening,
                        recognizing = isStartingSpeech || isVoiceProcessing && pendingUserTranscript.isBlank(),
                        queued = uiState.serverQueued,
                        inputError = inputError || ttsUnavailable && natural == null,
                        amplitude = visualAmplitude,
                        waveform = speakerWaveform,
                        modifier = Modifier.weight(1f),
                        controls = {
                            VoiceControlBar(
                                isListening = isListening,
                                isVoiceProcessing = isVoiceProcessing,
                                isStartingSpeech = isStartingSpeech,
                                isGenerating = isGenerating || audioPending,
                                isSpeaking = isSpeaking,
                                micEnabled = micEnabled || audioPending,
                                amplitude = visualAmplitude,
                                waveform = speakerWaveform,
                                onQuit = { requestQuit() },
                                onToggleVoice = { onToggleVoice() }
                            )
                        }
                    ) { compact ->
                        VoiceConversationCopy(
                            captionVisible = captionVisible && voice.captions,
                            captionScale = voice.captionSize.scale,
                            caption = displayedCaption,
                            activeSpokenChunk = activeSpokenChunk,
                            statusLabel = statusLabel,
                            showIdle = VoiceStateResolver.shouldShowIdlePrompt(
                                visualState = visualState,
                                hasCaption = voice.captions && (captionVisible || activeCaption.isVisible),
                                isStartingSpeech = isStartingSpeech
                            ),
                            compact = compact
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(uiState.serverControlsModel) { if (uiState.serverControlsModel) showModelPicker = false }
    if (showModelPicker && !uiState.serverControlsModel) {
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

    if (showVoiceSettings) {
        VoiceSessionSettingsSheet(
            search = searchControl,
            searchAvailable = uiState.webSearchAvailable,
            canConfigureInference = isModelReady && !configurationBusy,
            onSearchChange = { viewModel.onEvent(ChatEvent.ToggleWebSearch(it)) },
            onInference = {
                showVoiceSettings = false
                showVoiceInference = true
            },
            onDismiss = { showVoiceSettings = false },
            voice = voice,
            replyLanguage = spokenLanguage,
            canConfigureVoice = !configurationBusy,
            onVoice = {
                showVoiceSettings = false
                showVoicePicker = true
            },
            onReplyLanguage = {
                showVoiceSettings = false
                showReplyLanguage = true
            },
            onInputLanguage = {
                showVoiceSettings = false
                showInputLanguage = true
            },
            onVoiceChange = voices::update
        )
    }

    if (showVoicePicker) VoicePickerSheet(voices, onDismiss = { showVoicePicker = false })
    if (showInputLanguage) ReplyLanguageSheet(voice.inputLanguage, onSelect = { tag ->
        voices.update { it.copy(inputLanguage = tag) }
        showInputLanguage = false
    }, onDismiss = { showInputLanguage = false }, forSpeechInput = true)

    if (showReplyLanguage) ReplyLanguageSheet(spokenLanguage, onSelect = {
        viewModel.onEvent(ChatEvent.SetReplyLanguage(it))
        showReplyLanguage = false
    }, onDismiss = { showReplyLanguage = false })

    if (showVoiceInference) {
        InferenceSettingsSheet(
            current = uiState.inferenceSettings,
            defaultThinkingMode = uiState.defaultThinkingMode.takeIf { sharedRoom },
            showThinking = uiState.showThinking,
            onSave = {
                viewModel.onEvent(ChatEvent.UpdateInferenceSettings(it))
                showVoiceInference = false
            },
            onDismiss = { showVoiceInference = false }
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(stringResource(R.string.voice_mode_leave_while_active_title)) },
            text = { Text(stringResource(R.string.voice_mode_leave_while_active_message)) },
            confirmButton = {
                TextButton(onClick = { confirmLeave() }) {
                    Text(stringResource(R.string.voice_mode_leave_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun CompactModelNotch(
    modelState: ModelChipState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeChip = modelState as? ModelChipState.Ready
    val displayName = activeChip?.let { modelLoadingDisplayName(it.modelId, it.fileName) }
        ?: stringResource(R.string.voice_mode_choose_model)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        shadowElevation = 4.dp,
        modifier = modifier
            .widthIn(max = 240.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = displayName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun VoiceOrbVisualizer(
    visualState: VoiceVisualState,
    amplitude: Float,
    waveform: List<Float> = emptyList(),
    modifier: Modifier = Modifier,
    orbSize: Dp = 250.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orbMotion")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbRotation"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbPulse"
    )
    val waveformRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "waveformRotation"
    )

    val idlePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbIdlePhase"
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    // Mic level arrives in jumpy steps; ease it so the ring flows.
    val level by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 120),
        label = "orbLevel"
    )

    Box(
        modifier = modifier.size(orbSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension / 3.4f

            when (visualState) {
                VoiceVisualState.LISTENING -> {
                    val phase = rotation / 360f
                    // Soft halo that breathes with the voice.
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.28f * (0.5f + 0.5f * level)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = baseRadius * (1.9f + 0.4f * level)
                        ),
                        radius = baseRadius * (1.9f + 0.4f * level),
                        center = center
                    )
                    // Ripples leaving the orb, like a voice carrying outward.
                    repeat(2) { index ->
                        val t = (phase * 2f + index * 0.5f) % 1f
                        drawCircle(
                            color = secondaryColor.copy(alpha = (1f - t) * 0.40f * (0.35f + 0.65f * level)),
                            radius = baseRadius * (1.05f + 0.85f * t),
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                    // Voice-reactive bars around the core, fading primary -> tertiary.
                    val bars = 48
                    val inner = baseRadius * 1.08f
                    rotate(phase * 40f, center) {
                        repeat(bars) { index ->
                            val fraction = VoiceModePolicy.ringBarFraction(index, bars, phase, level)
                            val angle = (index.toFloat() / bars) * 2f * PI.toFloat()
                            val length = baseRadius * 0.62f * fraction
                            val dx = cos(angle.toDouble()).toFloat()
                            val dy = sin(angle.toDouble()).toFloat()
                            drawLine(
                                color = lerp(primaryColor, tertiaryColor, index.toFloat() / bars),
                                start = Offset(center.x + dx * inner, center.y + dy * inner),
                                end = Offset(center.x + dx * (inner + length), center.y + dy * (inner + length)),
                                strokeWidth = 3.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    // Core.
                    val coreRadius = baseRadius * (0.92f + 0.14f * level)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                lerp(primaryColor, Color.White, 0.25f),
                                primaryColor,
                                lerp(primaryColor, tertiaryColor, 0.6f)
                            ),
                            center = Offset(center.x - coreRadius * 0.25f, center.y - coreRadius * 0.3f),
                            radius = coreRadius * 1.4f
                        ),
                        radius = coreRadius,
                        center = center
                    )
                }

                VoiceVisualState.THINKING -> {
                    rotate(rotation, center) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(primaryColor, tertiaryColor, Color.Transparent, primaryColor),
                                center = center
                            ),
                            radius = baseRadius * 1.25f,
                            center = center,
                            style = Stroke(width = 4.dp.toPx())
                        )
                    }
                    rotate(-rotation * 1.3f, center) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(tertiaryColor, secondaryColor, Color.Transparent, tertiaryColor),
                                center = center
                            ),
                            radius = baseRadius * 1.45f,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(primaryColor.copy(alpha = 0.9f), tertiaryColor.copy(alpha = 0.6f)),
                            center = center,
                            radius = baseRadius * (0.85f + 0.15f * pulse)
                        ),
                        radius = baseRadius * (0.85f + 0.15f * pulse),
                        center = center
                    )
                }

                VoiceVisualState.SPEAKING -> {
                    if (waveform.isNotEmpty()) {
                        val sampleCount = waveform.size
                        val ring = Path()
                        fun point(i: Int): Offset {
                            // Averaged with its neighbours and joined by curves, the voice looks soft, not jagged.
                            val sample = (waveform[Math.floorMod(i - 1, sampleCount)] + 2 * waveform[Math.floorMod(i, sampleCount)] +
                                waveform[Math.floorMod(i + 1, sampleCount)]) / 4
                            val angle = (i.toFloat() / sampleCount) * 2f * PI.toFloat() - PI.toFloat() / 2f
                            val radius = baseRadius * (1.12f + 0.5f * sample)
                            return Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius)
                        }
                        val start = (point(sampleCount - 1) + point(0)) / 2f
                        ring.moveTo(start.x, start.y)
                        for (i in 0 until sampleCount) {
                            val control = point(i)
                            val end = (control + point(i + 1)) / 2f
                            ring.quadraticTo(control.x, control.y, end.x, end.y)
                        }
                        ring.close()
                        rotate(waveformRotation, center) {
                            drawPath(
                                path = ring,
                                brush = Brush.sweepGradient(
                                    colors = listOf(
                                        tertiaryColor,
                                        primaryColor,
                                        secondaryColor,
                                        tertiaryColor
                                    ),
                                    center = center
                                ),
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    tertiaryColor.copy(alpha = 0.55f),
                                    primaryColor.copy(alpha = 0.35f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = baseRadius * (0.90f + 0.18f * amplitude)
                            ),
                            radius = baseRadius * (0.90f + 0.18f * amplitude),
                            center = center
                        )
                    } else {
                        repeat(4) { index ->
                            val waveRadius = baseRadius * (
                                0.85f + 0.25f * sin(rotation * 0.05f + index * 1.5f)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(tertiaryColor, primaryColor, Color.Transparent),
                                    center = center,
                                    radius = waveRadius * 1.3f
                                ),
                                radius = waveRadius,
                                center = center,
                                alpha = 0.4f + 0.2f * sin(rotation * 0.1f + index)
                            )
                        }
                    }
                }

                else -> {
                    val t = idlePhase
                    val twoPi = 2f * PI.toFloat()
                    val breathe = 0.5f + 0.5f * sin(twoPi * t * 3f)
                    val core = baseRadius * (0.98f + 0.03f * breathe)

                    // Breathing halo.
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.20f + 0.12f * breathe),
                                Color.Transparent
                            ),
                            center = center,
                            radius = baseRadius * (1.75f + 0.12f * breathe)
                        ),
                        radius = baseRadius * (1.75f + 0.12f * breathe),
                        center = center
                    )
                    // Slow ripples, so the orb feels alive even when nothing is said.
                    repeat(2) { index ->
                        val r = (t * 2f + index * 0.5f) % 1f
                        drawCircle(
                            color = tertiaryColor.copy(alpha = (1f - r) * 0.22f),
                            radius = baseRadius * (1.0f + 0.7f * r),
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                    // Glass sphere with three colours swirling inside it.
                    val sphere = Path().apply {
                        addOval(Rect(center = center, radius = core))
                    }
                    clipPath(sphere) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.40f),
                                    tertiaryColor.copy(alpha = 0.28f)
                                ),
                                center = center,
                                radius = core
                            ),
                            radius = core,
                            center = center
                        )
                        val blobColors = listOf(primaryColor, tertiaryColor, secondaryColor)
                        blobColors.forEachIndexed { index, color ->
                            val (ox, oy) = VoiceModePolicy.idleBlobOffset(index, t)
                            val blobCenter = Offset(center.x + ox * core * 0.45f, center.y + oy * core * 0.45f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(color.copy(alpha = 0.85f), Color.Transparent),
                                    center = blobCenter,
                                    radius = core * 0.95f
                                ),
                                radius = core * 0.95f,
                                center = blobCenter
                            )
                        }
                        // Soft gloss, top-left.
                        val gloss = Offset(center.x - core * 0.30f, center.y - core * 0.38f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = 0.30f), Color.Transparent),
                                center = gloss,
                                radius = core * 0.55f
                            ),
                            radius = core * 0.55f,
                            center = gloss
                        )
                    }
                    // Slowly turning rim.
                    rotate(t * 360f, center) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    primaryColor,
                                    tertiaryColor.copy(alpha = 0.15f),
                                    secondaryColor,
                                    primaryColor
                                ),
                                center = center
                            ),
                            radius = core,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                    // Twinkling sparkles drifting around the orb.
                    val sparkles = 8
                    repeat(sparkles) { index ->
                        val direction = if (index % 2 == 0) 1f else -1f
                        val angle = twoPi * (index / sparkles.toFloat() + t * direction)
                        val distance = baseRadius * (1.45f + 0.25f * sin(twoPi * index * 0.37f))
                        val twinkle = 0.5f + 0.5f * sin(twoPi * (t * (2 + index % 3) + index / sparkles.toFloat()))
                        drawCircle(
                            color = lerp(primaryColor, tertiaryColor, index / sparkles.toFloat())
                                .copy(alpha = 0.25f + 0.65f * twinkle),
                            radius = (1.5f + 1.5f * twinkle).dp.toPx(),
                            center = Offset(
                                center.x + cos(angle.toDouble()).toFloat() * distance,
                                center.y + sin(angle.toDouble()).toFloat() * distance
                            )
                        )
                    }
                }
            }
        }
    }
}

/** Words around the spoken ones step back but stay readable. */
private const val CAPTION_REST_ALPHA = .8f

@Composable
internal fun VoiceFloatingCaption(
    caption: VoiceCaption,
    activeSpokenChunk: String,
    compact: Boolean,
    modifier: Modifier = Modifier,
    scale: Float = 1f
) {
    val highlighted = VoiceStateResolver.highlightCaption(caption.text, activeSpokenChunk)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 2.dp else 12.dp)
    ) {
        val annotatedText = buildAnnotatedString {
            if (highlighted.before.isNotEmpty()) {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = CAPTION_REST_ALPHA))) {
                    append(highlighted.before)
                }
            }
            withStyle(
                SpanStyle(
                    color = if (caption.isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
            ) {
                append(highlighted.active)
            }
            if (highlighted.after.isNotEmpty()) {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = CAPTION_REST_ALPHA))) {
                    append(highlighted.after)
                }
            }
        }

        Text(
            text = annotatedText,
            style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall)
                .let { it.copy(fontSize = it.fontSize * scale) },
            textAlign = TextAlign.Center,
            lineHeight = (if (compact) 23.sp else 32.sp) * scale
        )
    }
}

@Composable
internal fun VoiceControlBar(
    isListening: Boolean,
    isVoiceProcessing: Boolean,
    isStartingSpeech: Boolean,
    isGenerating: Boolean,
    isSpeaking: Boolean,
    micEnabled: Boolean,
    amplitude: Float,
    waveform: List<Float>,
    onQuit: () -> Unit,
    onToggleVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = isListening || isSpeaking || isGenerating || isVoiceProcessing || isStartingSpeech

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .clickable { onQuit() }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.voice_mode_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        VoiceWaveform(
            amplitude = amplitude,
            active = active,
            waveform = waveform,
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .padding(horizontal = 20.dp)
        )

        Surface(
            shape = CircleShape,
            color = when {
                isListening || isSpeaking -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.primary
            },
            contentColor = when {
                isListening || isSpeaking -> MaterialTheme.colorScheme.onErrorContainer
                else -> MaterialTheme.colorScheme.onPrimary
            },
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = isStartingSpeech || micEnabled || isSpeaking || isListening || isGenerating
                ) { onToggleVoice() }
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isStartingSpeech) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        imageVector = when {
                            isListening || isSpeaking -> Icons.Filled.Pause
                            isGenerating -> Icons.Filled.Stop
                            else -> Icons.Filled.Mic
                        },
                        contentDescription = stringResource(
                            when {
                                isListening -> R.string.voice_mode_stop_listening
                                isSpeaking -> R.string.voice_mode_stop_speaking
                                isGenerating -> R.string.chat_stop_generating_content_description
                                else -> R.string.voice_mode_start
                            }
                        ),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceWaveform(
    amplitude: Float,
    active: Boolean,
    waveform: List<Float>,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "miniWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (active) 900 else 1_800,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "miniWavePhase"
    )

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val barAlpha = if (active) 1f else 0.40f
    val realBars = remember(waveform, active) {
        if (active && waveform.isNotEmpty()) {
            VoiceModePolicy.resampleWaveform(waveform.toFloatArray(), REAL_WAVE_BARS)
        } else {
            emptyList()
        }
    }

    Canvas(modifier = modifier) {
        val count = REAL_WAVE_BARS
        val gap = voiceBarGap(size.width, count, 3.dp.toPx())
        val rawBarWidth = (size.width - gap * (count - 1)) / count
        val barWidth = rawBarWidth.coerceAtMost(6.dp.toPx())
        val totalWidth = barWidth * count + gap * (count - 1)
        val startX = (size.width - totalWidth) / 2f
        val brush = Brush.verticalGradient(
            colors = listOf(
                tertiary.copy(alpha = barAlpha),
                primary.copy(alpha = barAlpha)
            ),
            startY = 0f,
            endY = size.height
        )

        repeat(count) { index ->
            val fraction = realBars.getOrNull(index) ?: VoiceModePolicy.waveBarFraction(
                index = index,
                count = count,
                phase = phase,
                amplitude = amplitude
            )
            val height = (size.height * (0.10f + 0.65f * fraction)).coerceAtLeast(3.dp.toPx())
            val x = startX + index * (barWidth + gap)
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f)
            )
        }
    }
}

private const val REAL_WAVE_BARS = 20

/** Five theme-coloured bars breathing inside the orb while the model loads. */
@Composable
internal fun LoadingWaveMark(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "loadingWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "loadingWavePhase"
    )
    val barColor = MaterialTheme.colorScheme.onPrimary
    val fill = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.size(64.dp)) {
        drawCircle(color = fill.copy(alpha = 0.92f))
        val bars = 5
        val barWidth = size.width * 0.075f
        val gap = size.width * 0.08f
        val startX = (size.width - (bars * barWidth + (bars - 1) * gap)) / 2f
        repeat(bars) { index ->
            val height = size.height * 0.5f *
                VoiceModePolicy.waveBarFraction(index, bars, phase, amplitude = 0.9f)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(startX + index * (barWidth + gap), (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f)
            )
        }
    }
}

/** What to listen for. Offline is not forced: a phone without the language accepts that and then hears nothing. */
private fun speechRecognitionIntent(language: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
        VoiceModePolicy.recognitionPossiblyCompleteSilenceMillis())
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
        VoiceModePolicy.recognitionCompleteSilenceMillis())
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
        VoiceModePolicy.recognitionMinimumLengthMillis())
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}


@Composable
private fun VoiceModelNotchVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) { content() }
}
