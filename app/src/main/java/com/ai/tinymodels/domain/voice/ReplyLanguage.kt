package com.ai.tinymodels.domain.voice

import java.text.Normalizer
import java.util.Locale

/** A language the model can be asked to answer in. [tag] is stored; an empty tag means "same as the question". */
data class ReplyLanguage(val tag: String) {
    private val locale: Locale get() = Locale.forLanguageTag(tag)

    /** As its speakers write it, so everyone can find their own. */
    val ownName: String get() = locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    val englishName: String get() = locale.getDisplayLanguage(Locale.ENGLISH)

    companion object {
        val all: List<ReplyLanguage> = listOf(
            "en", "de", "es", "fr", "hi", "ja", "ru", "ta",
            "ar", "bn", "zh", "nl", "fil", "el", "gu", "he", "id", "it", "kn", "ko", "ml", "mr", "fa", "pl", "pt", "pa", "ro",
            "sv", "te", "th", "tr", "uk", "ur", "vi"
        ).map(::ReplyLanguage)

        fun search(query: String, displayLocale: Locale): List<ReplyLanguage> {
            val needle = searchKey(query)
            if (needle.isBlank()) return all
            return all.filter { language ->
                listOf(language.ownName, language.englishName,
                    language.locale.getDisplayLanguage(displayLocale), language.tag)
                    .any { needle in searchKey(it) }
            }
        }

        private fun searchKey(text: String): String =
            Normalizer.normalize(text.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")

        fun of(tag: String): ReplyLanguage? = all.firstOrNull { it.tag == tag }
    }
}

/** How a spoken reply should sound. [key] is stored and must never change. */
enum class VoiceTone(val key: String, internal val direction: String?) {
    NATURAL("natural", null),
    FRIENDLY("friendly", "warm and friendly, like talking to a good friend"),
    CALM("calm", "calm and soothing, in short unhurried sentences"),
    CHEERFUL("cheerful", "cheerful and upbeat, with energy"),
    PROFESSIONAL("professional", "professional, clear and to the point"),
    TEACHER("teacher", "patient and simple, like a good teacher explaining step by step");

    companion object {
        fun from(key: String?): VoiceTone = entries.firstOrNull { it.key == key } ?: NATURAL
    }
}

/** What is added to a request so the reply comes in the wanted language and tone. English, because every model reads it. */
object ReplyDirections {
    fun system(language: String, tone: VoiceTone, speaking: Boolean): String? = listOfNotNull(
        ReplyLanguage.of(language)?.let {
            "Always answer in ${it.englishName} (${it.ownName}), whatever language the question or the sources are in."
        },
        tone.direction?.takeIf { speaking }?.let { "Your reply is read aloud. Sound $it. Do not mention this." }
    ).joinToString("\n").ifEmpty { null }

    /** Small models forget the system text, so the language is repeated at the very end. */
    fun remind(prompt: String, language: String): String =
        ReplyLanguage.of(language)?.let { "$prompt\n\n(Answer in ${it.englishName}.)" } ?: prompt

    fun speechLocale(language: String, phone: Locale): Locale =
        if (ReplyLanguage.of(language) == null || Locale.forLanguageTag(language).language == phone.language) phone
        else Locale.forLanguageTag(language)
}
