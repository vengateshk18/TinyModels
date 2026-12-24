package com.ai.tinymodels.feature.chat.voice

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import java.io.File
import java.io.IOException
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
    fun cancelNatural() = addOns.cancel(AddOn.NATURAL_VOICES)
    fun removeNatural() = viewModelScope.launch {
        stop()
        addOns.remove(AddOn.NATURAL_VOICES)
        if (VoiceCatalog.speaker(preferences.value.voiceId) != null) update { it.copy(voiceId = "") }
    }

    fun speechLocale(): Locale = ReplyDirections.speechLocale(replyLanguage.value, Locale.getDefault())

    /** Null when the phone has to speak. */
    fun naturalVoice(id: String = preferences.value.voiceId): NaturalVoice? =
        VoiceCatalog.naturalFor(id, speechLocale(), download.value == AddOnState.Ready)

    /** Writes speech into [file] and says whether that worked. Pieces come out in the order they were asked for. */
    fun synthesize(voice: NaturalVoice, text: String, file: File, done: (Boolean) -> Unit) {
        val before = speaking.lastOrNull()
        speaking.removeAll { it.isCompleted }
        speaking += viewModelScope.launch {
            before?.join()
            done(write(voice, text, file))
        }
    }

    private suspend fun write(voice: NaturalVoice, text: String, file: File): Boolean {
        val samples = host.speak(text, voice.language, voice.speaker, preferences.value.speed) ?: return false
        if (samples.isEmpty()) return false
        return withContext(Dispatchers.IO) {
            try {
                file.outputStream().use { writeWav(samples, VoiceEngine.SAMPLE_RATE, it) }
                true
            } catch (_: IOException) {
                false
            }
        }
    }

    /** Reads a whole message, or a sample. [finished] hears whether anything could be said. */
    fun read(voice: NaturalVoice, text: String, finished: (Boolean) -> Unit) {
        stop()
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
        val pieces = VoiceModePolicy.speechChunks(text, VoiceModePolicy.MAX_SPOKEN_PIECE_CHARS).mapNotNull { piece ->
            val file = try { File.createTempFile("voice_tts_", ".wav", context.cacheDir) } catch (_: IOException) { return@mapNotNull null }
            Triple("read-${UUID.randomUUID()}", piece, file)
        }
        if (pieces.isEmpty()) {
            stop()
            return finished(false)
        }
        // All of them first: the queue is finished as soon as it is empty.
        pieces.forEach { (id, piece, file) -> queue.enqueue(id, "read", piece, file) }
        pieces.forEach { (id, piece, file) ->
            synthesize(voice, piece, file) { worked -> if (worked) queue.markSynthesized(id) else queue.markFailed(id) }
        }
    }

    fun stop() {
        speaking.forEach { it.cancel() }
        speaking.clear()
        reader?.release()
        reader = null
    }

    override fun onCleared() {
        stop()
        screens.toList().forEach(::letGo)
    }
}
