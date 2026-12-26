package com.ai.tinymodels.feature.chat.voice

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaDataSource
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * Plays synthesized WAV audio through [MediaPlayer] so a [Visualizer] can read the
 * actual speaker output. Each clip is synthesized first, then played in the
 * order the text stream produced it.
 */
class VoiceTtsPlaybackQueue {

    private data class Clip(
        val utteranceId: String,
        val messageId: String,
        val text: String,
        val completedOffset: Int,
        var file: File? = null,
        var wav: ByteArray? = null,
        var synthesized: Boolean = false
    )

    private class Playback(val clip: Clip, val player: MediaPlayer) {
        var prepared = false
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val clips = ArrayDeque<Clip>()
    private var current: Playback? = null
    private var upcoming: Playback? = null
    private var visualizer: Visualizer? = null
    private var released = false
    private var lastWaveformAt = 0L

    /** For voices that cannot change their own pitch. */
    var pitch: Float = 1f

    val hasPending: Boolean get() = current != null || upcoming != null || clips.isNotEmpty()

    var onClipStart: (messageId: String, text: String) -> Unit = { _, _ -> }
    var onClipCompleted: (messageId: String, offset: Int) -> Unit = { _, _ -> }
    var onWaveform: (bars: List<Float>, amplitude: Float) -> Unit = { _, _ -> }
    var onAllFinished: () -> Unit = {}
    var onPlaybackError: () -> Unit = {}

    fun enqueue(utteranceId: String, messageId: String, text: String, completedOffset: Int = 0) {
        if (!released) clips.addLast(Clip(utteranceId, messageId, text, completedOffset))
    }

    /** Attach a phone engine's output file only while this utterance is still queued. */
    fun attachFile(utteranceId: String, file: File): Boolean {
        val clip = clips.firstOrNull { it.utteranceId == utteranceId }
        if (clip == null) {
            file.delete()
            return false
        }
        clip.file = file
        return true
    }

    fun markSynthesized(utteranceId: String, wav: ByteArray? = null): Boolean {
        val clip = clips.firstOrNull { it.utteranceId == utteranceId } ?: return false
        if (clip.synthesized) return false
        clip.wav = wav
        clip.synthesized = true
        advance()
        return true
    }

    fun markFailed(utteranceId: String) {
        val clip = clips.firstOrNull { it.utteranceId == utteranceId } ?: return
        clips.remove(clip)
        clip.file?.delete()
        onPlaybackError()
        advance()
    }

    fun stop() {
        releaseVisualizer()
        val active = current
        val next = upcoming
        current = null
        upcoming = null
        active?.close()
        next?.close()
        while (clips.isNotEmpty()) clips.removeFirst().file?.delete()
        lastWaveformAt = 0L
    }

    fun release() {
        released = true
        stop()
    }

    private fun advance() {
        if (released) return
        val next = upcoming
        if (current == null && next?.prepared == true) {
            upcoming = null
            current = next
            try {
                val player = next.player
                if (pitch != 1f && next.clip.wav != null) {
                    player.playbackParams = player.playbackParams.setPitch(pitch).setSpeed(1f)
                }
                player.start()
                onClipStart(next.clip.messageId, next.clip.text)
                attachVisualizer(player.audioSessionId, next.clip.utteranceId)
            } catch (_: RuntimeException) {
                finish(next, failed = true)
                return
            }
        }
        if (upcoming == null && clips.firstOrNull()?.synthesized == true) {
            prepare(clips.removeFirst())
        } else if (!hasPending) {
            onAllFinished()
        }
    }

    private fun prepare(clip: Clip) {
        val playback = Playback(clip, MediaPlayer())
        upcoming = playback
        try {
            val player = playback.player
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            val wav = clip.wav
            if (wav != null) player.setDataSource(WavDataSource(wav))
            else player.setDataSource(checkNotNull(clip.file).absolutePath)
            player.setOnPreparedListener {
                if (upcoming === playback) {
                    playback.prepared = true
                    advance()
                }
            }
            player.setOnCompletionListener { finish(playback, failed = false) }
            player.setOnErrorListener { _, _, _ -> finish(playback, failed = true); true }
            player.prepareAsync()
        } catch (_: java.io.IOException) {
            finish(playback, failed = true)
        } catch (_: RuntimeException) {
            finish(playback, failed = true)
        }
    }

    private class WavDataSource(private val bytes: ByteArray) : MediaDataSource() {
        override fun getSize(): Long = bytes.size.toLong()
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size == 0) return 0
            if (position < 0 || position >= bytes.size) return -1
            val start = position.toInt()
            val count = minOf(size, bytes.size - start)
            bytes.copyInto(buffer, offset, start, start + count)
            return count
        }

        override fun close() = Unit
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
                                if (!released && current?.clip?.utteranceId == clipId) {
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

    private fun finish(playback: Playback, failed: Boolean) {
        when {
            current === playback -> {
                current = null
                releaseVisualizer()
            }
            upcoming === playback -> upcoming = null
            else -> return
        }
        playback.close()
        if (failed) onPlaybackError()
        else onClipCompleted(playback.clip.messageId, playback.clip.completedOffset)
        advance()
    }

    private fun Playback.close() {
        player.setOnPreparedListener(null)
        player.setOnCompletionListener(null)
        player.setOnErrorListener(null)
        runCatching { player.release() }
        clip.file?.delete()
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
