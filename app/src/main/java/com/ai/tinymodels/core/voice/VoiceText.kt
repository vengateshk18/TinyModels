package com.ai.tinymodels.core.voice

import java.text.Normalizer

/** Prepares text exactly as the natural voices (Supertonic 3) saw it in training; anything else is mispronounced. */
internal object VoiceText {
    private val sentenceEnd = Regex("(?<=[.!?])\\s+|(?<=[。！？])")
    private val abbreviation = Regex("(?:\\b(?:Mr|Mrs|Ms|Dr|Prof|Sr|Jr|Ph\\.D|etc|e\\.g|i\\.e|vs|Inc|Ltd|Co|Corp|St|Ave|Blvd)|\\b\\p{Lu})\\.$")
    private const val CLOSING = ".!?;:,'\")]}…。」』】〉》›»“”‘’"

    /** Null when nothing in [text] can be said. */
    fun prepare(text: String, language: String): String? {
        var clean = text.replace('‑', '-').replace('´', '\'')
        clean = Normalizer.normalize(clean, Normalizer.Form.NFKD)
        clean = buildString {
            clean.codePoints().forEach { code -> if (!isPictograph(code)) appendCodePoint(code) }
        }
        clean = clean.replace(Regex("[–—]"), "-").replace('_', ' ')
            .replace(Regex("[“”]"), "\"").replace(Regex("[‘’`]"), "'")
            .replace(Regex("[\\[\\]|/#→←]"), " ").replace(Regex("[♥☆♡©\\\\]"), "")
            .replace("@", " at ").replace("e.g.,", "for example, ").replace("i.e.,", "that is, ")
        for (mark in ",.!?;:'") clean = clean.replace(" $mark", "$mark")
        while ("\"\"" in clean) clean = clean.replace("\"\"", "\"")
        while ("''" in clean) clean = clean.replace("''", "'")
        clean = clean.replace(Regex("\\s+"), " ").trim()
        if (clean.none(Char::isLetterOrDigit)) return null
        if (clean.last() !in CLOSING) clean += "."
        return "<$language>$clean</$language>"
    }

    private fun isPictograph(code: Int): Boolean =
        code in 0x1F300..0x1FAFF || code in 0x2600..0x27BF || code in 0x1F1E6..0x1F1FF

    /** Longer pieces lose words, so text is cut at sentences first, then at spaces. */
    fun pieces(text: String, limit: Int): List<String> {
        val sentences = mutableListOf<String>()
        for (part in text.split(sentenceEnd).map(String::trim).filter(String::isNotEmpty)) {
            val last = sentences.lastOrNull()
            if (last != null && abbreviation.containsMatchIn(last)) sentences[sentences.lastIndex] = "$last $part" else sentences += part
        }
        val pieces = mutableListOf<String>()
        for (sentence in sentences) {
            val last = pieces.lastOrNull()
            if (last != null && last.length + 1 + sentence.length <= limit) {
                pieces[pieces.lastIndex] = "$last $sentence"
                continue
            }
            var rest = sentence
            while (rest.length > limit) {
                val cut = rest.lastIndexOf(' ', limit).takeIf { it > 0 } ?: limit
                pieces += rest.substring(0, cut).trim()
                rest = rest.substring(cut).trim()
            }
            if (rest.isNotEmpty()) pieces += rest
        }
        return pieces
    }

    fun limit(language: String): Int = if (language == "ja" || language == "ko") 120 else 300
}
