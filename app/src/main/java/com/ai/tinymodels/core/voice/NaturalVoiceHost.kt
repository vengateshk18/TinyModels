package com.ai.tinymodels.core.voice

import com.ai.tinymodels.core.common.TinyLog
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal interface VoiceEngine : AutoCloseable {
    /** The spoken text as samples at [SAMPLE_RATE]; empty when there is nothing to say. */
    suspend fun speak(text: String, language: String, speaker: Int, speed: Float): FloatArray

    companion object { const val SAMPLE_RATE = 44_100 }
}

/**
 * Owns the natural voices. They can warm up before the first sentence and are freed when the last screen that
 * speaks has closed, so they never stay in memory unused.
 */
class NaturalVoiceHost internal constructor(
    private val dispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
    private val open: () -> VoiceEngine
) {
    private val mutex = Mutex()
    private val lock = Any()
    private val owners = mutableSetOf<Any>()
    private var engine: VoiceEngine? = null

    private val wanted: Boolean get() = synchronized(lock) { owners.isNotEmpty() }

    fun retain(owner: Any) { synchronized(lock) { owners += owner } }

    /** Can be called while a screen closes; a sentence in progress finishes first. */
    fun release(owner: Any) {
        val last = synchronized(lock) { owners.remove(owner) && owners.isEmpty() }
        if (last) scope.launch(dispatcher) { mutex.withLock { closeIfUnused() } }
    }

    /** Preloads for an active screen. Optional work never owns the engine by itself. */
    suspend fun warm() {
        usingEngine { _, _ -> Unit }
    }

    /** Null when it did not work: use another voice. */
    suspend fun speak(text: String, language: String, speaker: Int, speed: Float): FloatArray? =
        usingEngine { voice, loaded ->
            val start = System.nanoTime()
            voice.speak(text, language, speaker, speed).also {
                TinyLog.i(TAG, "${it.size * 1_000L / VoiceEngine.SAMPLE_RATE} ms of speech in " +
                    "${(System.nanoTime() - start) / 1_000_000} ms, warm=$loaded")
            }
        }

    private suspend fun <T> usingEngine(use: suspend (VoiceEngine, Boolean) -> T): T? = withContext(dispatcher) {
        mutex.withLock {
            if (!wanted) return@withLock null
            try {
                val start = System.nanoTime()
                val loaded = engine != null
                val voice = engine ?: open().also {
                    engine = it
                    TinyLog.i(TAG, "Voice engine opened in ${(System.nanoTime() - start) / 1_000_000} ms")
                }
                use(voice, loaded)
            } catch (failure: IOException) {
                unavailable(failure)
            } catch (failure: ai.onnxruntime.OrtException) {
                unavailable(failure)
            } catch (failure: OutOfMemoryError) {
                unavailable(failure)
            } catch (failure: LinkageError) {
                unavailable(failure)
            }
        }
    }

    private fun unavailable(failure: Throwable): Nothing? {
        TinyLog.w(TAG, "Natural voice failed: ${failure.javaClass.simpleName}")
        engine?.close()
        engine = null
        return null
    }

    private fun closeIfUnused() {
        if (wanted) return
        engine?.close()
        engine = null
    }

    private companion object { const val TAG = "NaturalVoice" }
}
