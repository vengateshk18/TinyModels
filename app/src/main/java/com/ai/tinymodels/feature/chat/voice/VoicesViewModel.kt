package com.ai.tinymodels.feature.chat.voice

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.voice.NaturalVoiceHost
import com.ai.tinymodels.core.voice.VoiceEngine
import com.ai.tinymodels.core.voice.writeWav
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.addons.AddOnStore
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.domain.voice.NaturalVoice
import com.ai.tinymodels.domain.voice.ReplyDirections
import com.ai.tinymodels.domain.voice.VoiceCatalog
import com.ai.tinymodels.domain.voice.VoicePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The chosen voice, its download, and speech made with it. The voice leaves memory with this screen. */
@HiltViewModel
class VoicesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val addOns: AddOnStore,
    private val host: NaturalVoiceHost
) : ViewModel() {
    private val screens = mutableSetOf<Any>()
    private val speaking = mutableListOf<Job>()
    private val samples = mutableListOf<Job>()
    private var reader: VoiceTtsPlaybackQueue? = null

    val preferences = settings.settings.map { it.voice }.stateIn(viewModelScope, SharingStarted.Eagerly, VoicePreferences())
    val replyLanguage = settings.settings.map { it.replyLanguage }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val download = addOns.observe(AddOn.NATURAL_VOICES).stateIn(viewModelScope, SharingStarted.Eagerly, AddOnState.Missing)

    fun hold(screen: Any) {
        screens += screen
        host.retain(screen)
    }

    fun letGo(screen: Any) {
        screens -= screen
        host.release(screen)
    }

    fun update(change: (VoicePreferences) -> VoicePreferences) {
        viewModelScope.launch { settings.setVoicePreferences(change(settings.getSettings().voice)) }
    }

    fun downloadNatural() = viewModelScope.launch { addOns.download(AddOn.NATURAL_VOICES) }
    fun pauseNatural() = addOns.cancel(AddOn.NATURAL_VOICES)
    fun discardNatural() { viewModelScope.launch { addOns.discard(AddOn.NATURAL_VOICES) } }
    fun removeNatural() = viewModelScope.launch {
        stop()
        addOns.remove(AddOn.NATURAL_VOICES)
        if (VoiceCatalog.speaker(preferences.value.voiceId) != null) update { it.copy(voiceId = "") }
    }

    fun speechLocale(): Locale = ReplyDirections.speechLocale(replyLanguage.value, Locale.getDefault())

    /** Null when the phone has to speak. */
    fun naturalVoice(id: String = preferences.value.voiceId): NaturalVoice? =
        VoiceCatalog.naturalFor(id, speechLocale(), download.value == AddOnState.Ready)

    suspend fun warmSelectedVoice() {
        val ram = MemoryUtils.snapshot(context)
        if (MemoryUtils.hasHeadroom(ram, VOICE_WARMUP_BYTES, maxOf(ram.thresholdBytes, VOICE_MEMORY_FLOOR))) {
            host.warm()
        }
    }

    /** Makes WAV audio in order without putting natural voice clips on disk. */
    fun synthesize(voice: NaturalVoice, text: String, done: (ByteArray?) -> Unit) {
        synthesizeIn(speaking, voice, text, done)
    }

    private fun synthesizeIn(jobs: MutableList<Job>, voice: NaturalVoice, text: String, done: (ByteArray?) -> Unit) {
        val before = jobs.lastOrNull()
        val speed = preferences.value.speed
        jobs.removeAll { it.isCompleted }
        jobs += viewModelScope.launch {
            before?.join()
            val samples = host.speak(text, voice.language, voice.speaker, speed)
            val wav = samples?.takeIf { it.isNotEmpty() }?.let {
                withContext(Dispatchers.Default) {
                    ByteArrayOutputStream(44 + it.size * 2).apply {
                        writeWav(it, VoiceEngine.SAMPLE_RATE, this)
                    }.toByteArray()
                }
            }
            done(wav)
        }
    }

    /** Reads a whole message, or a sample. [finished] hears whether anything could be said. */
    fun read(voice: NaturalVoice, text: String, finished: (Boolean) -> Unit) {
        stopReader()
        val queue = VoiceTtsPlaybackQueue()
        reader = queue
        queue.pitch = preferences.value.pitch
        var spoke = false
        queue.onClipStart = { _, _ -> spoke = true }
        queue.onAllFinished = {
            if (reader === queue) {
                reader = null
                queue.release()
                finished(spoke)
            }
        }
        // Short pieces, so the first words are heard soon.
        val pieces = VoiceModePolicy.speechChunks(text, VoiceModePolicy.MAX_SPOKEN_PIECE_CHARS)
            .map { piece -> "read-${UUID.randomUUID()}" to piece }
        if (pieces.isEmpty()) {
            stopReader()
            return finished(false)
        }
        // Register them all before a clip can finish.
        pieces.forEach { (id, piece) -> queue.enqueue(id, "read", piece) }
        pieces.forEach { (id, piece) ->
            synthesizeIn(samples, voice, piece) { wav -> if (wav != null) queue.markSynthesized(id, wav) else queue.markFailed(id) }
        }
    }

    fun stop() {
        speaking.forEach { it.cancel() }
        speaking.clear()
        stopReader()
    }

    fun stopReader() {
        samples.forEach { it.cancel() }
        samples.clear()
        reader?.release()
        reader = null
    }

    override fun onCleared() {
        stop()
        screens.toList().forEach(::letGo)
    }
    private companion object {
        const val VOICE_WARMUP_BYTES = 512L * 1024 * 1024
        const val VOICE_MEMORY_FLOOR = 400L * 1024 * 1024
    }
}
