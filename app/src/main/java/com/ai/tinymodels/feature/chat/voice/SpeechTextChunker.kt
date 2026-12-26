package com.ai.tinymodels.feature.chat.voice

/**
 * Incrementally extracts speakable chunks from cumulative streamed text.
 *
 * Feed the full current text on each update via [consume]; it returns only
 * newly completed sentence-like segments so TTS can speak replies "live"
 * without repeating already-spoken text. Call [flush] at the end to speak any
 * remaining trailing fragment.
 */
class SpeechTextChunker {
    private companion object {
        /** A comma, semicolon or colon followed by whitespace. */
        val CLAUSE_BREAK = Regex("""[,;:](?=\s)""")
        const val MIN_FIRST_CLAUSE_CHARS = 20
        val ABBREVIATIONS = setOf("dr", "mr", "mrs", "ms", "prof", "sr", "jr", "st", "vs", "no", "approx")
    }

    private var consumedUpTo: Int = 0
    private var lastText: String = ""

    /**
     * Returns newly completed speakable chunks from [fullText] (cumulative).
     * A chunk is completed when it ends with sentence punctuation or a newline
     * boundary (including punctuation at end of the current text).
     */
    fun consume(fullText: String): List<String> = consumeWithOffsets(fullText).map { it.text }

    internal data class SpeechChunk(val text: String, val end: Int)

    internal fun consumeWithOffsets(fullText: String): List<SpeechChunk> {
        reconcileWithRewrite(fullText)
        lastText = fullText
        if (consumedUpTo > fullText.length) consumedUpTo = 0
        if (consumedUpTo >= fullText.length) return emptyList()

        val pending = fullText.substring(consumedUpTo)
        val chunks = mutableListOf<SpeechChunk>()
        // Boundaries: sentence punctuation followed by whitespace, punctuation at end,
        // or one/more newlines.
        val boundary = Regex("""(?<=[.!?])(?:\s+|$)|\n+""")
        var searchFrom = 0
        var lastEnd = 0
        while (true) {
            val match = boundary.find(pending, searchFrom) ?: break
            // For end-of-string punctuation match, range can be at end with zero-width feel;
            // include the punctuation and any trailing spaces in the chunk, advance by match end.
            val end = match.range.last + 1
            if (isFalseBoundary(pending, match)) {
                searchFrom = end
                if (end >= pending.length) break
                continue
            }
            val raw = pending.substring(lastEnd, end)
            val chunk = raw.trim()
            if (chunk.isNotEmpty()) {
                chunks.add(SpeechChunk(chunk, consumedUpTo + end))
            }
            lastEnd = end
            searchFrom = end
            if (end >= pending.length) break
        }
        if (chunks.isEmpty() && consumedUpTo == 0) {
            // Time to first word matters more than prosody: the very first
            // chunk may end at a clause break instead of a full sentence.
            val clauseEnd = firstClauseEnd(pending)
            if (clauseEnd > 0) {
                chunks.add(SpeechChunk(pending.substring(0, clauseEnd).trim(), clauseEnd))
                lastEnd = clauseEnd
            } else {
                // The following whitespace proves that the last word is complete.
                val words = Regex("\\S+\\s+").findAll(pending).take(7).toList()
                if (words.size == 7 && words.last().range.last >= 28 && pending.length > 40) {
                    lastEnd = words.last().range.last + 1
                    chunks += SpeechChunk(pending.substring(0, lastEnd).trim(), lastEnd)
                }
            }
        }
        if (lastEnd > 0) {
            consumedUpTo += lastEnd
        }
        return chunks
    }

    /** End index (after the comma) of the first clause long enough to speak, or -1. */
    private fun firstClauseEnd(pending: String): Int =
        CLAUSE_BREAK.findAll(pending)
            .firstOrNull { it.range.first >= MIN_FIRST_CLAUSE_CHARS }
            ?.let { it.range.first + 1 }
            ?: -1

    /**
     * A '.' is not a sentence end when it may still grow into a number
     * ("3." -> "3.14": it sits at the very end of the text), follows a list
     * number ("1."), or closes an abbreviation ("Dr.", "e.g.", "U.S."). The
     * final flush still speaks a genuine trailing period.
     */
    private fun isFalseBoundary(pending: String, match: MatchResult): Boolean {
        if (match.value.startsWith("\n")) return false
        val dot = match.range.first - 1
        if (dot < 0 || pending[dot] != '.') return false
        // Zero-width match at the very end: the next character is unknown.
        if (match.range.first >= pending.length) return true
        val wordStart = pending.lastIndexOfAny(charArrayOf(' ', '\t', '\n'), dot) + 1
        val word = pending.substring(wordStart, dot)
        if (word.isNotEmpty() && word.all { it.isDigit() }) return true
        if (word.lowercase() in ABBREVIATIONS) return true
        // Dotted initialisms: "e.g", "i.e", "U.S"
        return word.contains('.') && word.split('.').all { it.length == 1 }
    }

    /**
     * Streamed text is normally append-only, but the thinking parser can
     * reclassify earlier text (a lead-in becomes reasoning), so the already
     * spoken prefix may no longer match. A stale offset would then skip or
     * repeat words; rewind to where the old and new text still agree.
     */
    private fun reconcileWithRewrite(fullText: String) {
        if (consumedUpTo == 0 || lastText.length < consumedUpTo) return
        val spoken = lastText.substring(0, consumedUpTo)
        if (fullText.startsWith(spoken)) return
        var common = 0
        val limit = minOf(spoken.length, fullText.length)
        while (common < limit && spoken[common] == fullText[common]) common++
        // Snap back to a word boundary so a coincidental shared first letter
        // ("A long…" vs "Answer…") cannot start the chunk mid-word.
        consumedUpTo = fullText.substring(0, common).lastIndexOfAny(charArrayOf(' ', '\n', '\t')) + 1
    }

    /** Returns any remaining unspoken text from the last consumed input and marks it as consumed. */
    fun flush(): String? = flush(lastText)

    /** Flushes remaining text from [fullText] that hasn't been consumed yet. */
    fun flush(fullText: String): String? {
        reconcileWithRewrite(fullText)
        lastText = fullText
        if (consumedUpTo > fullText.length) consumedUpTo = 0
        if (consumedUpTo >= fullText.length) return null
        val remaining = fullText.substring(consumedUpTo).trim()
        consumedUpTo = fullText.length
        return remaining.takeIf { it.isNotEmpty() }
    }

    fun consumedOffset(): Int = consumedUpTo

    fun restore(offset: Int) {
        consumedUpTo = offset.coerceAtLeast(0)
        lastText = ""
    }

    fun reset() {
        consumedUpTo = 0
        lastText = ""
    }
}