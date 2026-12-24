package com.ai.tinymodels.feature.chat.voice

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * Plays TTS WAV files through [MediaPlayer] so a [Visualizer] can read the
 * actual speaker output. Each clip is synthesized first, then played in the
 * order the text stream produced it.
 */
class VoiceTtsPlaybackQueue {

    private data class Clip(
        val utteranceId: String,
        val messageId: String,
        val text: String,
        val file: File,
        var synthesized: Boolean = false
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val clips = ArrayDeque<Clip>()
    private var player: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private var current: Clip? = null
    private var released = false
    private var lastWaveformAt = 0L

    /** For voices that cannot change their own pitch. */
    var pitch: Float = 1f

    var onClipStart: (messageId: String, text: String) -> Unit = { _, _ -> }
    var onWaveform: (bars: List<Float>, amplitude: Float) -> Unit = { _, _ -> }
    var onAllFinished: () -> Unit = {}
    var onPlaybackError: () -> Unit = {}

    fun enqueue(utteranceId: String, messageId: String, text: String, file: File) {
        if (released) {
            file.delete()
            return
        }
        clips.addLast(Clip(utteranceId, messageId, text, file))
    }

    fun markSynthesized(utteranceId: String) {
        if (released) return
        val clip = clips.firstOrNull { it.utteranceId == utteranceId } ?: return
        clip.synthesized = true
        playNextIfIdle()
    }

    fun markFailed(utteranceId: String) {
        if (released) return
        val clip = clips.firstOrNull { it.utteranceId == utteranceId } ?: return
        clips.remove(clip)
        clip.file.delete()
        if (clips.isEmpty() && current == null) {
            onAllFinished()
        } else {
            playNextIfIdle()
        }
    }

    fun stop() {
        val activeClip = current
        current = null
        releaseVisualizer()

        val activePlayer = player
        player = null
        activePlayer?.setOnCompletionListener(null)
        activePlayer?.setOnErrorListener(null)
        runCatching { activePlayer?.stop() }
        runCatching { activePlayer?.release() }
        activeClip?.file?.delete()

        while (clips.isNotEmpty()) {
            clips.removeFirst().file.delete()
        }
        lastWaveformAt = 0L
    }

    fun release() {
        stop()
        released = true
    }

    private fun playNextIfIdle() {
        if (released || current != null || player != null) return
        val next = clips.firstOrNull() ?: return
        if (!next.synthesized) return
        clips.removeFirst()
        current = next
        start(next)
    }

    private fun start(clip: Clip) {
        onClipStart(clip.messageId, clip.text)
        val mediaPlayer = MediaPlayer()
        player = mediaPlayer
        try {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mediaPlayer.setDataSource(clip.file.absolutePath)
            mediaPlayer.setOnCompletionListener { finishCurrent() }
            mediaPlayer.setOnErrorListener { _, _, _ ->
                onPlaybackError()
                finishCurrent()
                true
            }
            mediaPlayer.prepare()
            if (pitch != 1f) mediaPlayer.playbackParams = mediaPlayer.playbackParams.setPitch(pitch).setSpeed(1f)
            mediaPlayer.start()
            attachVisualizer(mediaPlayer.audioSessionId, clip.utteranceId)
        } catch (_: Throwable) {
            onPlaybackError()
            finishCurrent()
        }
    }

    private fun attachVisualizer(sessionId: Int, clipId: String) {
        releaseVisualizer()
        lastWaveformAt = 0L
        if (sessionId == 0) return
        runCatching {
            val range = Visualizer.getCaptureSizeRange()
            val captureSize = range[1].coerceAtMost(512)
            val effect = Visualizer(sessionId).apply {
                this.captureSize = captureSize
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) {
                            val bytes = waveform ?: return
                            val now = SystemClock.uptimeMillis()
                            if (now - lastWaveformAt < 33L) return
                            lastWaveformAt = now
                            val samples = FloatArray(bytes.size) { index ->
                                ((bytes[index].toInt() and 0xFF) - 128) / 128f
                            }
                            val bars = VoiceModePolicy.resampleWaveform(samples, WAVEFORM_BARS)
                            val amplitude = VoiceModePolicy.waveformAmplitude(samples)
                            mainHandler.post {
                                if (!released && current?.utteranceId == clipId) {
                                    onWaveform(bars, amplitude)
                                }
                            }
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) = Unit
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    true,
                    false
                )
                enabled = true
            }
            visualizer = effect
        }
    }

    private fun finishCurrent() {
        val clip = current ?: return
        current = null
        releaseVisualizer()

        val activePlayer = player
        player = null
        activePlayer?.setOnCompletionListener(null)
        activePlayer?.setOnErrorListener(null)
        runCatching { activePlayer?.stop() }
        runCatching { activePlayer?.release() }
        clip.file.delete()

        if (clips.isEmpty()) {
            onAllFinished()
        } else {
            playNextIfIdle()
        }
    }

    private fun releaseVisualizer() {
        val effect = visualizer
        visualizer = null
        if (effect != null) {
            runCatching { effect.enabled = false }
            runCatching { effect.release() }
        }
    }

    private companion object {
        const val WAVEFORM_BARS = 32
    }
}
