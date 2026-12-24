package com.ai.tinymodels.feature.chat.voice

import android.speech.tts.TextToSpeech
import com.ai.tinymodels.domain.voice.PhoneVoice
import com.ai.tinymodels.domain.voice.VoiceCatalog
import com.ai.tinymodels.domain.voice.VoicePreferences
import java.util.Locale

/** Some speech services throw instead of answering, so every call to them is guarded. */
internal fun TextToSpeech.phoneVoices(): List<PhoneVoice> = runCatching {
    voices.orEmpty().map {
        PhoneVoice(it.name, it.locale, it.quality, it.isNetworkConnectionRequired,
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty())
    }
}.getOrDefault(emptyList())

/** Sets language, voice, speed and pitch. False when the phone cannot speak [locale] or English. */
internal fun TextToSpeech.use(preferences: VoicePreferences, locale: Locale): Boolean {
    fun speaks(wanted: Locale): Boolean =
        runCatching { setLanguage(wanted) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE
    val able = speaks(locale) || speaks(Locale.US)
    if (able) VoiceCatalog.phoneFor(preferences.voiceId, phoneVoices(), locale)?.phoneName?.let { name ->
        runCatching { voices.orEmpty().firstOrNull { it.name == name }?.let { voice = it } }
    }
    runCatching {
        setSpeechRate(preferences.speed)
        setPitch(preferences.pitch)
    }
    return able
}
