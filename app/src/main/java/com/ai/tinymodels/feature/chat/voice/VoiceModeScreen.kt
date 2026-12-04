package com.ai.tinymodels.feature.chat.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.chat.ChatViewModel
import com.ai.tinymodels.feature.chat.components.ModelFilePickerSheet
import com.ai.tinymodels.feature.chat.model.ChatEvent
import com.ai.tinymodels.feature.chat.model.GenerationState
import com.ai.tinymodels.feature.chat.model.ModelChipState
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
    viewModel: ChatViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadedFiles by viewModel.downloadedFiles.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val speechRecognizerAvailable = remember(context) { SpeechRecognizer.isRecognitionAvailable(context) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var isListening by remember { mutableStateOf(false) }
    var isVoiceProcessing by remember { mutableStateOf(false) }
    var isStartingSpeech by remember { mutableStateOf(false) }
    var hasStartedOnce by rememberSaveable { mutableStateOf(false) }
    var pendingVoiceStart by remember { mutableStateOf(false) }
    var voiceRmsDb by remember { mutableStateOf(0f) }
    var partialTranscript by remember { mutableStateOf("") }
    var pendingUserTranscript by rememberSaveable { mutableStateOf("") }
    var showModelPicker by rememberSaveable { mutableStateOf(false) }
    var showLeaveDialog by rememberSaveable { mutableStateOf(false) }

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsUnavailable by remember { mutableStateOf(false) }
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
    val micEnabled = VoiceModePolicy.micEnabled(
        isModelReady = isModelReady,
        isGenerating = isGenerating,
        isListening = isListening,
        isVoiceProcessing = isVoiceProcessing,
        isStarting = isStartingSpeech
    ) && speechRecognizerAvailable

    val visualState = remember(isModelReady, isListening, isVoiceProcessing, isGenerating, isSpeaking) {
        VoiceStateResolver.resolveState(
            isModelReady = isModelReady,
            isListening = isListening,
            isVoiceProcessing = isVoiceProcessing,
            isGenerating = isGenerating,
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

    fun startListening() {
        if (!speechRecognizerAvailable) {
            showSnackbar(resources.getString(R.string.voice_mode_unavailable))
            return
        }
        if (!isModelReady || isGenerating || isListening || isVoiceProcessing || isStartingSpeech) return
        autoListenPending = false
        hasStartedOnce = true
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
        pendingUserTranscript = ""
        spokenChunks = emptyList()
        speakerAmplitude = null
        speakerWaveform = emptyList()

        val recognizer = speechRecognizer
            ?: runCatching { createVoiceRecognizer(context) }
                .getOrNull()
                ?.also { speechRecognizer = it }
        if (recognizer == null) {
            isStartingSpeech = false
            isListening = false
            isVoiceProcessing = false
            viewModel.onEvent(ChatEvent.SetListening(false))
            showSnackbar(resources.getString(R.string.voice_mode_unavailable))
            return
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!isStartingSpeech && !isListening) return
                isStartingSpeech = false
                isListening = true
                partialTranscript = ""
                viewModel.onEvent(ChatEvent.SetListening(true))
            }

            override fun onBeginningOfSpeech() {
                if (!isStartingSpeech && !isListening) return
                isStartingSpeech = false
                isListening = true
                viewModel.onEvent(ChatEvent.SetListening(true))
            }

            override fun onRmsChanged(rmsdB: Float) { voiceRmsDb = rmsdB }
            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                voiceRmsDb = 0f
                if (isListening) {
                    isListening = false
                    isVoiceProcessing = true
                    viewModel.onEvent(ChatEvent.SetListening(false))
                }
            }

            override fun onError(error: Int) {
                if (!isStartingSpeech && !isListening && !isVoiceProcessing) return
                isStartingSpeech = false
                isListening = false
                isVoiceProcessing = false
                voiceRmsDb = 0f
                partialTranscript = ""
                pendingUserTranscript = ""
                speechFilter.reset()
                viewModel.onEvent(ChatEvent.SetListening(false))
                val message = if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    R.string.voice_mode_permission_denied
                } else {
                    R.string.voice_mode_error
                }
                showSnackbar(resources.getString(message))
            }

            override fun onResults(results: Bundle?) {
                if (!isStartingSpeech && !isListening && !isVoiceProcessing) return
                isStartingSpeech = false
                isListening = false
                voiceRmsDb = 0f
                partialTranscript = ""
                viewModel.onEvent(ChatEvent.SetListening(false))
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = VoiceModePolicy.normalizeTranscript(matches?.firstOrNull().orEmpty())
                if (transcript.isNotEmpty()) {
                    // Keep processing + the final transcript on screen until the
                    // chat actually flips to GENERATING. sendMessage() has to
                    // create/open the chat and persist the user row first.
                    pendingUserTranscript = transcript
                    isVoiceProcessing = true
                    chunker.reset()
                    speechFilter.reset()
                    spokenChunks = emptyList()
                    speakerAmplitude = null
                    speakerWaveform = emptyList()
                    viewModel.onEvent(ChatEvent.SendMessage(transcript, null))
                } else {
                    isVoiceProcessing = false
                    pendingUserTranscript = ""
                    showSnackbar(resources.getString(R.string.voice_mode_error))
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!isListening) return
                partialTranscript = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Give the user room for a natural pause. Support varies by
            // recognizer, but Google's on-device engine honours these.
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                VoiceModePolicy.recognitionPossiblyCompleteSilenceMillis()
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                VoiceModePolicy.recognitionCompleteSilenceMillis()
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                VoiceModePolicy.recognitionMinimumLengthMillis()
            )
            // Do not force EXTRA_PREFER_OFFLINE. Devices without an offline
            // language pack accept the flag and then fail with no result.
        }

        runCatching {
            recognizer.startListening(intent)
        }.onFailure {
            isStartingSpeech = false
            isListening = false
            voiceRmsDb = 0f
            partialTranscript = ""
            viewModel.onEvent(ChatEvent.SetListening(false))
            showSnackbar(resources.getString(R.string.voice_mode_unavailable))
        }
    }

    fun cancelSpeechStart() {
        isStartingSpeech = false
        isListening = false
        voiceRmsDb = 0f
        partialTranscript = ""
        pendingUserTranscript = ""
        runCatching { speechRecognizer?.cancel() }
        viewModel.onEvent(ChatEvent.SetListening(false))
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && pendingVoiceStart) {
            pendingVoiceStart = false
            startListening()
        } else {
            pendingVoiceStart = false
            if (!granted) showSnackbar(resources.getString(R.string.voice_mode_permission_denied))
        }
    }

    fun requestVoice() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startListening()
        } else {
            pendingVoiceStart = true
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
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
                mainHandler.post { ttsPlayback.markSynthesized(utteranceId) }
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
    LaunchedEffect(ttsReady, tts) {
        val engine = tts ?: return@LaunchedEffect
        if (!ttsReady) return@LaunchedEffect

        runCatching {
            engine.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            engine.setSpeechRate(1f)
            engine.setPitch(1f)
        }

        val defaultLanguage = runCatching { engine.setLanguage(Locale.getDefault()) }
            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        val languageOk = defaultLanguage != TextToSpeech.LANG_MISSING_DATA &&
            defaultLanguage != TextToSpeech.LANG_NOT_SUPPORTED
        if (!languageOk) {
            val fallback = runCatching { engine.setLanguage(Locale.US) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            val fallbackOk = fallback != TextToSpeech.LANG_MISSING_DATA &&
                fallback != TextToSpeech.LANG_NOT_SUPPORTED
            if (!fallbackOk) ttsUnavailable = true
        }
    }

    LaunchedEffect(ttsUnavailable) {
        if (ttsUnavailable) {
            ttsPlayback.stop()
            activeSpokenChunk = ""
            spokenChunks = emptyList()
            speakerAmplitude = null
            speakerWaveform = emptyList()
            viewModel.onEvent(ChatEvent.SetSpeaking(false))
        }
    }

    val latestAssistantMessage = uiState.messages.lastOrNull { !it.isUser }
    val latestAssistantText = latestAssistantMessage?.text.orEmpty()
    val isAssistantStreaming = latestAssistantMessage?.isStreaming == true
    val latestAssistantId by rememberUpdatedState(latestAssistantMessage?.id)
    val latestAssistantStreaming by rememberUpdatedState(isAssistantStreaming)

    // Keep the playback queue's callbacks pointing at the latest Compose state.
    SideEffect {
        ttsPlayback.onClipStart = { messageId, text ->
            currentTtsPlaybackMessageId = messageId
            activeSpokenChunk = text
            spokenChunks = (spokenChunks + text).takeLast(2)
            speakerAmplitude = null
            speakerWaveform = emptyList()
            viewModel.onEvent(ChatEvent.SetSpeaking(true))
        }
        ttsPlayback.onWaveform = { bars, amplitude ->
            speakerWaveform = bars
            speakerAmplitude = amplitude
        }
        ttsPlayback.onAllFinished = {
            val finishedId = currentTtsPlaybackMessageId
            currentTtsPlaybackMessageId = null
            activeSpokenChunk = ""
            speakerAmplitude = null
            speakerWaveform = emptyList()
            // Only mark the message as fully spoken once the assistant turn is
            // complete. Mid-stream queue drains must not block later chunks.
            if (
                finishedId != null &&
                finishedId == latestAssistantId &&
                !latestAssistantStreaming &&
                finishedId !in spokenMessageIds
            ) {
                spokenMessageIds = (spokenMessageIds + finishedId).distinct().takeLast(20)
                savedTtsMessageId = finishedId
                savedTtsConsumedOffset = latestAssistantMessage?.text?.length ?: savedTtsConsumedOffset
            }
            autoListenPending = true
            viewModel.onEvent(ChatEvent.SetSpeaking(false))
        }
        ttsPlayback.onPlaybackError = {
            showSnackbar(resources.getString(R.string.voice_mode_error))
        }
    }

    // Auto-listen only after the user has opened the mic once. Entering the
    // screen or finishing model loading must never start capture by itself.
    LaunchedEffect(isGenerating, isSpeaking, autoListenPending, hasStartedOnce) {
        val turnJustFinished = !isGenerating && !isSpeaking && autoListenPending
        if (VoiceStateResolver.shouldAutoListen(
                isModelReady = isModelReady,
                micAvailable = speechRecognizerAvailable,
                turnJustFinished = turnJustFinished,
                hasStartedOnce = hasStartedOnce
            )
        ) {
            autoListenPending = false
            requestVoice()
        }
    }

    // A recognizer that never reaches onReadyForSpeech must not leave the UI
    // stuck on "Listening". Drop back to idle so the user can tap again.
    LaunchedEffect(isStartingSpeech) {
        if (!isStartingSpeech) return@LaunchedEffect
        delay(VoiceModePolicy.micStartTimeoutMillis())
        if (isStartingSpeech) {
            cancelSpeechStart()
            showSnackbar(resources.getString(R.string.voice_mode_error))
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
            speechFilter.reset()
            showSnackbar(resources.getString(R.string.voice_mode_error))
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

    // Once ChatViewModel flips to GENERATING, the optimistic user bubble and
    // assistant placeholder are already in uiState.messages. Only then retire
    // the local pending transcript.
    LaunchedEffect(isGenerating) {
        if (isGenerating) {
            isVoiceProcessing = false
            pendingUserTranscript = ""
        }
    }

    // If the chat never starts generating, do not leave the mic locked forever.
    LaunchedEffect(pendingUserTranscript, isGenerating) {
        if (pendingUserTranscript.isBlank() || isGenerating) return@LaunchedEffect
        delay(VoiceModePolicy.turnSubmitTimeoutMillis())
        if (!isGenerating && pendingUserTranscript.isNotBlank()) {
            pendingUserTranscript = ""
            isVoiceProcessing = false
            speechFilter.reset()
            showSnackbar(resources.getString(R.string.chat_error_couldnt_start_conversation_retry))
        }
    }

    fun synthesizeChunk(
        engine: TextToSpeech,
        messageId: String,
        chunk: String,
        suffix: String
    ) {
        val uttId = "utt-$messageId-${System.nanoTime()}-$suffix"
        val file = runCatching {
            File.createTempFile("voice_tts_", ".wav", context.cacheDir)
        }.getOrNull() ?: return
        ttsPlayback.enqueue(uttId, messageId, chunk, file)
        val result = runCatching {
            engine.synthesizeToFile(chunk, Bundle(), file, uttId)
        }.getOrDefault(TextToSpeech.ERROR)
        if (result != TextToSpeech.SUCCESS) {
            ttsPlayback.markFailed(uttId)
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
    // plain text and synthesized to a file for MediaPlayer playback.
    LaunchedEffect(latestAssistantText, isAssistantStreaming, ttsReady) {
        val engine = tts ?: return@LaunchedEffect
        if (!ttsReady || ttsUnavailable) return@LaunchedEffect
        val message = latestAssistantMessage ?: return@LaunchedEffect
        if (!VoiceModePolicy.shouldSynthesizeMessage(message.id, spokenMessageIds.toSet())) {
            return@LaunchedEffect
        }

        if (isAssistantStreaming) {
            val newChunks = chunker.consume(latestAssistantText)
            savedTtsMessageId = message.id
            savedTtsConsumedOffset = chunker.consumedOffset()
            for ((idx, rawChunk) in newChunks.withIndex()) {
                val chunk = speechFilter.filter(rawChunk)
                if (chunk.isEmpty()) continue
                // Short pieces keep each caption on screen and start audio sooner.
                VoiceModePolicy.speechChunks(chunk, VoiceModePolicy.MAX_SPOKEN_PIECE_CHARS)
                    .forEachIndexed { pieceIdx, piece ->
                        synthesizeChunk(engine, message.id, piece, "stream-$idx-$pieceIdx")
                    }
            }
        } else {
            val remaining = if (latestAssistantText.isNotEmpty()) {
                chunker.flush(latestAssistantText)
                    ?.let { speechFilter.filter(it) }
                    ?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            savedTtsMessageId = message.id
            savedTtsConsumedOffset = latestAssistantText.length
            if (remaining != null) {
                VoiceModePolicy.speechChunks(remaining, VoiceModePolicy.MAX_SPOKEN_PIECE_CHARS)
                    .forEachIndexed { pieceIdx, piece ->
                        synthesizeChunk(engine, message.id, piece, "final-$pieceIdx")
                    }
            } else if (currentTtsPlaybackMessageId == null && message.id !in spokenMessageIds) {
                // Nothing speakable remains; mark complete so recreation does not reprocess.
                spokenMessageIds = (spokenMessageIds + message.id).distinct().takeLast(20)
            }
        }
    }

    fun stopSpeaking() {
        autoListenPending = false
        currentTtsPlaybackMessageId = null
        activeSpokenChunk = ""
        spokenChunks = emptyList()
        speakerAmplitude = null
        speakerWaveform = emptyList()
        ttsPlayback.stop()
        runCatching { tts?.stop() }
        viewModel.onEvent(ChatEvent.SetSpeaking(false))
    }

    fun requestQuit() {
        if (isGenerating || isSpeaking) {
            showLeaveDialog = true
        } else {
            onBack()
        }
    }

    fun confirmLeave() {
        showLeaveDialog = false
        if (isSpeaking) stopSpeaking()
        if (isGenerating) viewModel.onEvent(ChatEvent.CancelGeneration)
        onBack()
    }

    DisposableEffect(Unit) {
        // Voice replies are spoken as they stream, so the model must not
        // reason silently first. The ViewModel switches the session to
        // answer-only while this screen is open.
        viewModel.onEvent(ChatEvent.SetVoiceMode(true))
        onDispose {
            val changingConfigurations =
                context.findActivity()?.isChangingConfigurations == true
            if (!changingConfigurations) {
                viewModel.onEvent(ChatEvent.SetVoiceMode(false))
            }
            ttsPlayback.release()
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            tts = null
            ttsReady = false
            if (!changingConfigurations) {
                viewModel.onEvent(ChatEvent.SetSpeaking(false))
            }

            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            isStartingSpeech = false
            isListening = false
            isVoiceProcessing = false
            speechFilter.reset()
            viewModel.onEvent(ChatEvent.SetListening(false))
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
        when (
            VoiceModePolicy.toggleAction(
                isStartingSpeech = isStartingSpeech,
                isSpeaking = isSpeaking,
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
                stopSpeaking()
                if (isGenerating) viewModel.onEvent(ChatEvent.CancelGeneration)
            }
            VoiceToggleAction.STOP_LISTENING -> stopListeningAndSend()
            VoiceToggleAction.START_LISTENING -> requestVoice()
        }
    }

    val activeChip = uiState.model as? ModelChipState.Ready
    val modelLoading = uiState.model is ModelChipState.Loading

    // Caption content follows the last two TTS chunks while speaking.
    val activeCaption = remember(
        uiState.messages,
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
            messages = uiState.messages,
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

    val statusLabel = when {
        isStartingSpeech -> null
        isListening -> stringResource(R.string.voice_mode_listening_title)
        isVoiceProcessing && pendingUserTranscript.isBlank() ->
            stringResource(R.string.voice_mode_processing_title)
        isVoiceProcessing -> stringResource(R.string.voice_mode_generating_title)
        isSpeaking -> stringResource(R.string.voice_mode_speaking_title)
        isGenerating -> stringResource(R.string.voice_mode_generating_title)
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
                // Top-center model chip, directly below the camera cutout/status
                // area. A settings action can later sit at the row's end without
                // shifting the chip.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = VoiceModePolicy.CHIP_TOP_PADDING_DP.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CompactModelNotch(
                        modelState = uiState.model,
                        onClick = { showModelPicker = true }
                    )
                }

                when {
                    !uiState.hasDownloadedModels -> {
                        ModelSetupState(
                            hasDownloadedModels = false,
                            isModelLoading = false,
                            onChooseModel = { showModelPicker = true },
                            onOpenModels = onNavigateToModels,
                            onQuit = { requestQuit() },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    !isModelReady -> {
                        ModelSetupState(
                            hasDownloadedModels = true,
                            isModelLoading = modelLoading,
                            onChooseModel = { showModelPicker = true },
                            onOpenModels = onNavigateToModels,
                            onQuit = { requestQuit() },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    else -> {
                        if (isLandscape) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(0.45f)
                                        .fillMaxHeight(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        VoiceOrbVisualizer(
                                            visualState = visualState,
                                            amplitude = visualAmplitude,
                                            waveform = speakerWaveform,
                                            orbSize = 200.dp
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(0.55f)
                                        .fillMaxHeight(),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    VoiceCaptionArea(
                                        captionVisible = captionVisible,
                                        caption = displayedCaption,
                                        activeSpokenChunk = activeSpokenChunk,
                                        statusLabel = statusLabel,
                                        showIdle = VoiceStateResolver.shouldShowIdlePrompt(
                                            visualState = visualState,
                                            hasCaption = captionVisible || activeCaption.isVisible,
                                            isStartingSpeech = isStartingSpeech
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                    )

                                    VoiceControlBar(
                                        isListening = isListening,
                                        isVoiceProcessing = isVoiceProcessing,
                                        isStartingSpeech = isStartingSpeech,
                                        isGenerating = isGenerating,
                                        isSpeaking = isSpeaking,
                                        micEnabled = micEnabled,
                                        amplitude = visualAmplitude,
                                        waveform = speakerWaveform,
                                        onQuit = { requestQuit() },
                                        onToggleVoice = { onToggleVoice() }
                                    )
                                }
                            }
                        } else {
                            // Portrait: same clean voice canvas as ChatGPT/Perplexity.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(0.44f),
                                contentAlignment = Alignment.Center
                            ) {
                                VoiceOrbVisualizer(
                                    visualState = visualState,
                                    amplitude = visualAmplitude,
                                    waveform = speakerWaveform
                                )
                            }

                            VoiceCaptionArea(
                                captionVisible = captionVisible,
                                caption = displayedCaption,
                                activeSpokenChunk = activeSpokenChunk,
                                statusLabel = statusLabel,
                                showIdle = VoiceStateResolver.shouldShowIdlePrompt(
                                    visualState = visualState,
                                    hasCaption = captionVisible || activeCaption.isVisible,
                                    isStartingSpeech = isStartingSpeech
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(0.30f)
                                    .padding(horizontal = 24.dp)
                            )

                            VoiceControlBar(
                                isListening = isListening,
                                isVoiceProcessing = isVoiceProcessing,
                                isStartingSpeech = isStartingSpeech,
                                isGenerating = isGenerating,
                                isSpeaking = isSpeaking,
                                micEnabled = micEnabled,
                                amplitude = visualAmplitude,
                                waveform = speakerWaveform,
                                onQuit = { requestQuit() },
                                onToggleVoice = { onToggleVoice() },
                                modifier = Modifier.padding(bottom = 16.dp, start = 24.dp, end = 24.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showModelPicker) {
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
private fun VoiceCaptionArea(
    captionVisible: Boolean,
    caption: VoiceCaption?,
    activeSpokenChunk: String,
    statusLabel: String?,
    showIdle: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = captionVisible,
            enter = fadeIn(animationSpec = tween(300)),
            exit = fadeOut(animationSpec = tween(400))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                statusLabel?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
                caption?.let {
                    VoiceFloatingCaption(
                        caption = it,
                        activeSpokenChunk = activeSpokenChunk
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showIdle,
            enter = fadeIn(animationSpec = tween(300)),
            exit = fadeOut(animationSpec = tween(250))
        ) {
            IdleVoicePrompt()
        }
    }
}

/**
 * Idle guidance is deliberately not a second, invisible start button. The only
 * way to open the microphone is the explicit mic control at the bottom.
 */
@Composable
private fun IdleVoicePrompt(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.voice_mode_ready_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.voice_mode_ready_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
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
    val displayName = activeChip?.fileName?.removeSuffix(".gguf") ?: stringResource(R.string.voice_mode_choose_model)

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
private fun VoiceOrbVisualizer(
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
                        for (i in 0..sampleCount) {
                            val sample = waveform[i % sampleCount]
                            val angle = (i.toFloat() / sampleCount) * 2f * PI.toFloat() -
                                PI.toFloat() / 2f
                            val radius = baseRadius * (0.86f + 0.64f * sample)
                            val x = center.x + cos(angle.toDouble()).toFloat() * radius
                            val y = center.y + sin(angle.toDouble()).toFloat() * radius
                            if (i == 0) ring.moveTo(x, y) else ring.lineTo(x, y)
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

@Composable
private fun VoiceFloatingCaption(
    caption: VoiceCaption,
    activeSpokenChunk: String,
    modifier: Modifier = Modifier
) {
    val highlighted = VoiceStateResolver.highlightCaption(caption.text, activeSpokenChunk)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        val annotatedText = buildAnnotatedString {
            if (highlighted.before.isNotEmpty()) {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f))) {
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
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f))) {
                    append(highlighted.after)
                }
            }
        }

        Text(
            text = annotatedText,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            lineHeight = 32.sp
        )
    }
}

@Composable
private fun VoiceControlBar(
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
        val gap = 3.dp.toPx()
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
private fun LoadingWaveMark(modifier: Modifier = Modifier) {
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

@Composable
private fun ModelSetupState(
    hasDownloadedModels: Boolean,
    isModelLoading: Boolean,
    onChooseModel: () -> Unit,
    onOpenModels: () -> Unit,
    onQuit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // The same living orb as the conversation, so loading feels like the
        // assistant waking up instead of a generic dialog.
        Box(contentAlignment = Alignment.Center) {
            VoiceOrbVisualizer(
                visualState = if (isModelLoading) VoiceVisualState.THINKING else VoiceVisualState.IDLE,
                amplitude = if (isModelLoading) 0.35f else 0.1f,
                orbSize = 220.dp
            )
            if (isModelLoading) {
                LoadingWaveMark()
            }
        }
        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.voice_mode_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.voice_mode_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(28.dp))
        if (isModelLoading) {
            // Load progress is not a reliable percentage (it starts mid-way and
            // the screen switches as soon as the engine is ready), so show
            // activity instead of a number.
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(6.dp)
                    .clip(CircleShape),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.chat_model_loading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            if (!hasDownloadedModels) {
                Text(
                    text = stringResource(R.string.voice_mode_no_model),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onQuit() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.voice_mode_back),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Button(
                    onClick = if (hasDownloadedModels) onChooseModel else onOpenModels
                ) {
                    Text(
                        stringResource(
                            if (hasDownloadedModels) R.string.voice_mode_choose_model
                            else R.string.voice_mode_no_model_action
                        )
                    )
                }
            }
        }
    }
}

/**
 * Prefer the on-device recognizer when the platform has one. It keeps working
 * without a network round trip and avoids devices that advertise recognition
 * only through a service the app cannot bind to.
 */
private fun createVoiceRecognizer(context: Context): SpeechRecognizer {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    ) {
        runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }
            .getOrNull()
            ?.let { return it }
    }
    return SpeechRecognizer.createSpeechRecognizer(context)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
