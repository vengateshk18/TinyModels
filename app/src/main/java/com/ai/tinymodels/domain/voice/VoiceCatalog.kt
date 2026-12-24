package com.ai.tinymodels.domain.voice

import java.util.Locale

enum class VoiceGender { WOMAN, MAN, UNKNOWN }

/** What Android tells about one of the phone's voices. */
data class PhoneVoice(val name: String, val locale: Locale, val quality: Int, val needsNetwork: Boolean, val installed: Boolean)

/** A voice people can pick. [number] tells voices of the same gender apart. */
data class VoiceOption(val id: String, val gender: VoiceGender, val number: Int) {
    val phoneName: String? get() = id.removePrefix(VoiceCatalog.PHONE).takeIf { it != id }
}

data class NaturalVoice(val speaker: Int, val language: String)

object VoiceCatalog {
    internal const val PHONE = "phone:"
    private const val NATURAL = "natural:"

    val natural: List<VoiceOption> =
        (1..5).map { VoiceOption("${NATURAL}F$it", VoiceGender.WOMAN, it) } + (1..5).map { VoiceOption("${NATURAL}M$it", VoiceGender.MAN, it) }

    private val naturalLanguages = setOf(
        "en", "ko", "ja", "ar", "bg", "cs", "da", "de", "el", "es", "et", "fi", "fr", "hi", "hr", "hu", "id", "it", "lt", "lv", "nl",
        "pl", "pt", "ro", "ru", "sk", "sl", "sv", "tr", "uk", "vi"
    )

    /**
     * Android does not say who is speaking. These are the voices of Google's speech service, after the table
     * of the Readium project (github.com/readium/speech, BSD 3-Clause, © Readium Foundation).
     */
    private val women = setOf(
        "en-us-x-sfg", "en-us-x-tpc", "en-us-x-tpf", "en-us-x-iob", "en-us-x-iog", "en-gb-x-gba", "en-gb-x-gbc", "en-gb-x-gbg",
        "en-in-x-ena", "en-in-x-enc", "de-de-x-dea", "de-de-x-nfh", "es-es-x-eea", "es-es-x-eec", "es-es-x-eee", "es-us-x-esc",
        "es-us-x-sfb", "fr-fr-x-fra", "fr-fr-x-frc", "fr-fr-x-vlf", "hi-in-x-hia", "hi-in-x-hic", "ja-jp-x-htm", "ja-jp-x-jab",
        "ru-ru-x-dfc", "ru-ru-x-ruc", "ru-ru-x-rue", "ta-in-x-tac"
    )
    private val men = setOf(
        "en-us-x-iom", "en-us-x-iol", "en-us-x-tpd", "en-gb-x-rjs", "en-gb-x-gbb", "en-gb-x-gbd", "en-in-x-end", "en-in-x-ene",
        "de-de-x-deb", "de-de-x-deg", "es-es-x-eed", "es-es-x-eef", "es-us-x-esd", "es-us-x-esf", "fr-fr-x-frb", "fr-fr-x-frd",
        "hi-in-x-hid", "hi-in-x-hie", "ja-jp-x-jac", "ja-jp-x-jad", "ru-ru-x-rud", "ru-ru-x-ruf", "ta-in-x-tad"
    )

    private fun gender(name: String): VoiceGender {
        val key = name.lowercase().removeSuffix("-local").removeSuffix("-network")
        return when {
            key in women || "#female" in key -> VoiceGender.WOMAN
            key in men || "#male" in key -> VoiceGender.MAN
            else -> VoiceGender.UNKNOWN
        }
    }

    /** Voices that work offline in [locale]'s language, the ones from its own country first. */
    fun phone(voices: Collection<PhoneVoice>, locale: Locale): List<VoiceOption> = voices
        .filter { sameLanguage(it.locale, locale) && it.installed && !it.needsNetwork }
        .sortedWith(compareBy<PhoneVoice> { it.locale.country != locale.country }.thenByDescending { it.quality }.thenBy { it.name })
        .groupBy { gender(it.name) }
        .toSortedMap()
        .flatMap { (gender, group) -> group.mapIndexed { index, voice -> VoiceOption(PHONE + voice.name, gender, index + 1) } }

    // Android still reports some languages with their old codes.
    private fun sameLanguage(a: Locale, b: Locale) =
        a.language == b.language || Locale.forLanguageTag(a.toLanguageTag()).language == Locale.forLanguageTag(b.toLanguageTag()).language

    fun speaker(id: String): Int? = natural.indexOfFirst { it.id == id }.takeIf { it >= 0 }

    fun speaksNaturally(locale: Locale): Boolean = Locale.forLanguageTag(locale.toLanguageTag()).language in naturalLanguages

    /** Null when a voice of the phone has to speak. */
    fun naturalFor(id: String, locale: Locale, ready: Boolean): NaturalVoice? {
        val speaker = speaker(id) ?: return null
        return if (ready && speaksNaturally(locale)) NaturalVoice(speaker, Locale.forLanguageTag(locale.toLanguageTag()).language) else null
    }

    /** The phone voice for a choice, or one of the same gender in this language. Null lets the phone decide. */
    fun phoneFor(id: String, voices: Collection<PhoneVoice>, locale: Locale): VoiceOption? {
        if (id.isEmpty()) return null
        val offered = phone(voices, locale)
        offered.firstOrNull { it.id == id }?.let { return it }
        val gender = natural.firstOrNull { it.id == id }?.gender ?: gender(id.removePrefix(PHONE))
        return if (gender == VoiceGender.UNKNOWN) null else offered.firstOrNull { it.gender == gender }
    }
}
