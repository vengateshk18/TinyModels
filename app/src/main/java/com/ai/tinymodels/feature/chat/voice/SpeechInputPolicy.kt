package com.ai.tinymodels.feature.chat.voice

import android.speech.SpeechRecognizer
import java.util.Locale

internal enum class SpeechInputAction { NO_SPEECH, NETWORK, AUDIO, LANGUAGE, PERMISSION, UNAVAILABLE }

internal object SpeechInputPolicy {
    fun errorAction(code: Int) = when (code) {
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH -> SpeechInputAction.NO_SPEECH
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_SERVER -> SpeechInputAction.NETWORK
        SpeechRecognizer.ERROR_AUDIO -> SpeechInputAction.AUDIO
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechInputAction.LANGUAGE
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechInputAction.PERMISSION
        else -> SpeechInputAction.UNAVAILABLE
    }

    fun retry(code: Int, local: Boolean, alreadyRetried: Boolean): Boolean = !alreadyRetried &&
        (code in setOf(SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED) || local && errorAction(code) == SpeechInputAction.LANGUAGE)

    fun installed(requested: String, tags: List<String>): Boolean {
        val wanted = Locale.forLanguageTag(requested)
        return tags.any { tag ->
            val installed = Locale.forLanguageTag(tag)
            installed.language.isNotEmpty() && installed.language == wanted.language &&
                (wanted.country.isBlank() || installed.country.isBlank() || installed.country == wanted.country) &&
                (wanted.script.isBlank() || installed.script.isBlank() || installed.script == wanted.script)
        }
    }
}
