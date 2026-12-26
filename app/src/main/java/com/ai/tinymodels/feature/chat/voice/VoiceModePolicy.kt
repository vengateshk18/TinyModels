package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.feature.chat.model.UiChatMessage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.pow

enum class VoiceToggleAction { CANCEL_SPEECH_START, STOP_RESPONSE, STOP_LISTENING, START_LISTENING }

/** Pure rules for the voice-assistant screen. */
object VoiceModePolicy {

    const val MAX_SPOKEN_PIECE_CHARS = 80

    /** Gap between the status bar / camera cutout and the model chip. */
    const val CHIP_TOP_PADDING_DP = 16

    /**
     * Offset (each -1..1) of swirling blob [index] inside the idle orb.
     * Whole-number frequencies per loop make the path join up at phase 1, so
     * the looping animation never jumps; each blob has its own speed and path.
     */
    fun idleBlobOffset(index: Int, phase: Float): Pair<Float, Float> {
        val twoPi = 2f * PI.toFloat()
        val x = sin(twoPi * ((index + 1) * phase + index / 3f))
        val y = cos(twoPi * ((index + 2) * phase + index * 0.21f))
        return x to y
    }

    /**
     * Height (0..1) of one bar in the circular listening ring. Two whole-number
     * harmonics around the circle keep the first and last bar joined up, and
     * drifting [phase] makes the shape flow; [amplitude] is the mic level.
     */
    fun ringBarFraction(index: Int, count: Int, phase: Float, amplitude: Float): Float {
        if (count <= 0) return 0f
        val t = index.toFloat() / count
        val twoPi = 2f * PI.toFloat()
        val shape = (
            0.5f +
                0.28f * sin(twoPi * (3f * t + phase)) +
                0.22f * sin(twoPi * (5f * t - 1.7f * phase))
            ).coerceIn(0f, 1f)
        val floor = 0.08f
        return (floor + (1f - floor) * amplitude.coerceIn(0f, 1f) * shape).coerceIn(0f, 1f)
    }

    fun toggleAction(
        isStartingSpeech: Boolean,
        isSpeaking: Boolean,
        isListening: Boolean,
        isGenerating: Boolean
    ): VoiceToggleAction = when {
        isStartingSpeech -> VoiceToggleAction.CANCEL_SPEECH_START
        // Stopping must end the whole response. Silencing only the audio let
        // generation keep streaming, so the next chunk restarted speech.
        isSpeaking || isGenerating -> VoiceToggleAction.STOP_RESPONSE
        isListening -> VoiceToggleAction.STOP_LISTENING
        else -> VoiceToggleAction.START_LISTENING
    }

    /**
     * True when the last sound of a reply has ended. [handedOverId] is the reply whose whole text went to the
     * voice: its end may be an emoji or a code block, which makes no sound, so counting spoken letters is not enough.
     */
    fun replySpoken(finishedId: String?, latestId: String?, streaming: Boolean, handedOverId: String?): Boolean =
        finishedId != null && finishedId == latestId && !streaming && handedOverId == finishedId

    /** Marks [messageId] as spoken so no further chunk or tail flush is synthesized. */
    fun silence(spoken: Set<String>, messageId: String?): Set<String> =
        if (messageId == null) spoken else spoken + messageId

    fun micEnabled(
        isModelReady: Boolean,
        isGenerating: Boolean,
        isListening: Boolean,
        isVoiceProcessing: Boolean,
        isStarting: Boolean = false
    ): Boolean =
        isModelReady && !isGenerating && !isVoiceProcessing && !isStarting

    /** If the recognizer never becomes ready, fall back to idle after this. */
    fun micStartTimeoutMillis(): Long = 4_000L

    /** If speech ends but no final result arrives, unlock the mic after this. */
    fun recognitionResultTimeoutMillis(): Long = 8_000L

    /** Abandon a submitted transcript if generation never starts. */
    fun turnSubmitTimeoutMillis(): Long = 15_000L

    /**
     * Silence thresholds passed to SpeechRecognizer. Some recognizers ignore
     * these extras, but supported engines wait longer before declaring the
     * utterance complete, so a natural mid-sentence pause is not cut off.
     */
    fun recognitionPossiblyCompleteSilenceMillis(): Long = 1_000L

    fun recognitionCompleteSilenceMillis(): Long = 1_200L

    fun recognitionMinimumLengthMillis(): Long = 800L

    /** Restores the processed state after recreation without restarting capture. */
    fun shouldResumePendingProcessing(
        pendingUserTranscript: String,
        isGenerating: Boolean
    ): Boolean = pendingUserTranscript.isNotBlank() && !isGenerating

    /** A message that already produced audio must not be spoken again after rotation. */
    fun shouldSynthesizeMessage(
        messageId: String,
        spokenMessageIds: Set<String>
    ): Boolean = messageId !in spokenMessageIds

    /** RMS of centred PCM samples, scaled into a usable 0..1 animation value. */
    fun waveformAmplitude(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSquares = 0.0
        for (sample in samples) {
            sumSquares += sample.toDouble() * sample.toDouble()
        }
        val rms = sqrt(sumSquares / samples.size).toFloat()
        // Compress speech peaks so continuous dialogue doesn't pin the UI at max.
        return (rms * 1.8f).pow(0.85f).coerceIn(0f, 1f)
    }

    /** Resamples a waveform into fixed-width bars, using the peak in each bucket. */
    fun resampleWaveform(samples: FloatArray, count: Int): List<Float> {
        if (count <= 0) return emptyList()
        if (samples.isEmpty()) return List(count) { 0f }
        return List(count) { index ->
            val start = index * samples.size / count
            val end = (((index + 1) * samples.size / count).coerceAtLeast(start + 1))
                .coerceAtMost(samples.size)
            var peak = 0f
            for (i in start until end) {
                peak = maxOf(peak, abs(samples[i]))
            }
            (peak * 1.35f).pow(0.8f).coerceIn(0f, 1f)
        }
    }

    /**
     * Returns the latest assistant reply only when it is finished, speakable
     * and has not been spoken yet. Looking only at the newest assistant message
     * prevents a finished turn from replaying an older answer.
     */
    fun latestSpeakableAssistant(
        messages: List<UiChatMessage>,
        alreadySpokenMessageIds: Set<String>
    ): UiChatMessage? {
        if (messages.lastOrNull()?.isUser == true) return null
        val latest = messages.lastOrNull { !it.isUser } ?: return null
        if (latest.isStreaming) return null
        if (latest.text.isBlank()) return null
        if (latest.id in alreadySpokenMessageIds) return null
        return latest
    }

    /** Normalizes SpeechRecognizer RMS dB (-2..10 typical) into 0..1. */
    fun amplitudeFraction(rmsDb: Float): Float =
        ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)

    /**
     * Height fraction for one bar in the voice waveform. A centre-weighted
     * envelope keeps the wave organic instead of a flat equalizer.
     */
    fun waveBarFraction(
        index: Int,
        count: Int,
        phase: Float,
        amplitude: Float
    ): Float {
        if (count <= 0) return 0f
        val safeAmplitude = amplitude.coerceIn(0f, 1f)
        val centre = (count - 1) / 2f
        val distance = if (centre <= 0f) 0f else abs(index - centre) / centre
        val envelope = 1f - distance * 0.7f
        val oscillation = 0.5f + 0.5f * sin(
            (phase * 2f * PI.toFloat()) + (index * 0.72f)
        )
        val floor = 0.10f
        return (floor + (1f - floor) * safeAmplitude * envelope * oscillation)
            .coerceIn(0f, 1f)
    }

    /**
     * Splits a reply into TTS-safe chunks. `TextToSpeech.speak` rejects very
     * long input and can silently fail, so final answers are sent in pieces.
     */
    fun speechChunks(text: String, maxLength: Int = 2_800): List<String> {
        val normalized = text.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return emptyList()
        if (maxLength <= 0 || normalized.length <= maxLength) return listOf(normalized)

        val sentences = normalized.split(Regex("(?<=[.!?])\\s+"))
        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        fun flush() {
            if (current.isNotEmpty()) {
                chunks += current.toString()
                current.clear()
            }
        }

        for (sentence in sentences) {
            var remaining = sentence
            while (remaining.length > maxLength) {
                val breakAt = remaining.lastIndexOf(' ', maxLength)
                val cut = if (breakAt <= 0) maxLength else breakAt
                val piece = remaining.substring(0, cut).trim()
                if (piece.isNotEmpty()) {
                    flush()
                    chunks += piece
                }
                remaining = remaining.substring(cut).trim()
            }
            if (remaining.isEmpty()) continue

            val separator = if (current.isEmpty()) 0 else 1
            if (current.length + separator + remaining.length > maxLength) flush()
            if (current.isNotEmpty()) current.append(' ')
            current.append(remaining)
        }
        flush()
        return chunks
    }

    fun normalizeTranscript(transcript: String): String = transcript.trim()

    /**
     * Resolves active visual waveform amplitude dynamically depending on screen state.
     * When speaking or generating, audio output energy oscillates with speech.
     */
    fun outputAmplitude(
        micAmplitude: Float,
        phase: Float,
        isListening: Boolean,
        isSpeaking: Boolean,
        isGenerating: Boolean,
        speechPulse: Float = 0f,
        speakerAmplitude: Float? = null
    ): Float {
        if (isListening) return micAmplitude.coerceIn(0f, 1f)
        val p = phase * 2f * PI.toFloat()
        val osc = 0.5f + 0.5f * sin(p)
        // When a Visualizer is attached to the MediaPlayer rendering TTS, use
        // the measured speaker energy. The fallback keeps the orb moving on
        // devices where the Visualizer is unavailable.
        val wordOsc = 0.5f + 0.5f * sin(speechPulse * 1.7f)
        return when {
            isSpeaking && speakerAmplitude != null -> {
                val normalized = speakerAmplitude.coerceIn(0f, 1f).pow(0.75f)
                (0.18f + 0.62f * normalized).coerceIn(0f, 1f)
            }
            isSpeaking -> (0.30f + 0.35f * osc + 0.35f * wordOsc).coerceIn(0f, 1f)
            isGenerating -> (0.25f + 0.25f * osc).coerceIn(0f, 1f)
            else -> (0.08f + 0.06f * osc).coerceIn(0f, 1f)
        }
    }

    /** Heights for the 3-pill glowing visualizer (left, center, right). */
    fun pillHeights(
        amplitude: Float,
        phase: Float,
        isListening: Boolean,
        isSpeaking: Boolean,
        isGenerating: Boolean
    ): VisualPillHeights {
        val safeAmp = amplitude.coerceIn(0f, 1f)
        val p = phase * 2f * PI.toFloat()
        val sineLeft = 0.5f + 0.5f * sin(p)
        val sineCenter = 0.5f + 0.5f * sin(p + 1.2f)
        val sineRight = 0.5f + 0.5f * sin(p + 2.4f)

        return when {
            isListening -> {
                val centerH = (0.55f + 0.45f * safeAmp * sineCenter).coerceIn(0.2f, 1.0f)
                val leftH = (0.35f + 0.45f * safeAmp * sineLeft).coerceIn(0.15f, 0.85f)
                val rightH = (0.35f + 0.45f * safeAmp * sineRight).coerceIn(0.15f, 0.85f)
                VisualPillHeights(leftH, centerH, rightH)
            }
            isSpeaking -> {
                val centerH = (0.60f + 0.35f * sineCenter).coerceIn(0.25f, 0.95f)
                val leftH = (0.45f + 0.35f * sineLeft).coerceIn(0.20f, 0.80f)
                val rightH = (0.45f + 0.35f * sineRight).coerceIn(0.20f, 0.80f)
                VisualPillHeights(leftH, centerH, rightH)
            }
            isGenerating -> {
                val centerH = (0.50f + 0.25f * sineCenter).coerceIn(0.25f, 0.75f)
                val leftH = (0.40f + 0.25f * sineLeft).coerceIn(0.20f, 0.65f)
                val rightH = (0.40f + 0.25f * sineRight).coerceIn(0.20f, 0.65f)
                VisualPillHeights(leftH, centerH, rightH)
            }
            else -> {
                val centerH = (0.65f + 0.08f * sineCenter).coerceIn(0.50f, 0.75f)
                val leftH = (0.42f + 0.06f * sineLeft).coerceIn(0.35f, 0.50f)
                val rightH = (0.42f + 0.06f * sineRight).coerceIn(0.35f, 0.50f)
                VisualPillHeights(leftH, centerH, rightH)
            }
        }
    }
}

data class VisualPillHeights(
    val left: Float,
    val center: Float,
    val right: Float
)

