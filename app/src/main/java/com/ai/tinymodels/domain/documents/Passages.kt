package com.ai.tinymodels.domain.documents

import java.text.BreakIterator
import kotlin.math.ln

/** A piece of a document small enough to search and to fit in a prompt. */
data class Passage(val position: Int, val place: String?, val text: String)

object Passages {
    /** Measured by [size], roughly in model tokens. Two or three paragraphs. */
    const val MAX_SIZE = 260

    /**
     * About how many tokens a model needs: four English letters make one, but other scripts need
     * nearly one per letter.
     */
    fun size(text: String): Int {
        var plain = 0
        var other = 0
        text.forEach { if (it.code < 128) plain++ else other++ }
        return (plain + 3) / 4 + (other * 2 + 2) / 3
    }

    fun split(sections: List<DocumentSection>): List<Passage> = buildList {
        for (section in sections) {
            val pieces = if (section.rows) pack(section.text.split('\n').flatMap(::cut), "\n") else prose(section.text)
            pieces.forEach { add(Passage(size, section.place, it)) }
        }
    }

    private fun prose(text: String): List<String> {
        val out = mutableListOf<String>()
        val waiting = mutableListOf<String>()
        fun flush() {
            out += pack(waiting, "\n\n")
            waiting.clear()
        }
        for (paragraph in text.split(PARAGRAPH)) {
            if (paragraph.isBlank()) continue
            if (size(paragraph) <= MAX_SIZE) { waiting += paragraph; continue }
            flush()
            out += pack(sentences(paragraph).flatMap(::cut), " ")
        }
        flush()
        return out
    }

    /** Joins neighbours while they fit together. */
    private fun pack(pieces: List<String>, separator: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var used = 0
        for (piece in pieces) {
            val cost = size(piece) + 1
            if (current.isNotEmpty() && used + cost > MAX_SIZE) {
                out += current.toString()
                current.setLength(0)
                used = 0
            }
            if (current.isNotEmpty()) current.append(separator)
            current.append(piece)
            used += cost
        }
        if (current.isNotBlank()) out += current.toString()
        return out
    }

    private fun sentences(text: String): List<String> {
        val breaks = BreakIterator.getSentenceInstance().apply { setText(text) }
        val out = mutableListOf<String>()
        var from = breaks.first()
        while (true) {
            val to = breaks.next()
            if (to == BreakIterator.DONE) break
            text.substring(from, to).trim().takeIf(String::isNotEmpty)?.let(out::add)
            from = to
        }
        return out
    }

    /** Last resort for text without sentences: between words, or anywhere if there are no spaces. */
    private fun cut(text: String): List<String> {
        if (size(text) < MAX_SIZE) return listOf(text)
        val out = mutableListOf<String>()
        var from = 0
        while (from < text.length) {
            var to = from
            var plain = 0
            var other = 0
            while (to < text.length && plain / 4 + other * 2 / 3 < MAX_SIZE - 3) {
                if (text[to].code < 128) plain++ else other++
                to++
            }
            if (to < text.length) {
                val space = text.lastIndexOf(' ', to)
                if (space > from + (to - from) / 2) to = space + 1
                else if (text[to - 1].isHighSurrogate()) to--
            }
            text.substring(from, to).trim().takeIf(String::isNotEmpty)?.let(out::add)
            from = to
        }
        return out
    }

    private val PARAGRAPH = Regex("\\n\\s*\\n")
}

/** Splits text into the words that keyword search compares. */
object SearchWords {
    fun of(text: String): List<String> {
        val out = mutableListOf<String>()
        val word = StringBuilder()
        var joined = false
        fun flush() {
            if (word.isEmpty()) return
            if (joined) {
                // Chinese and Japanese have no spaces: every pair of neighbours counts as a word.
                if (word.length == 1) out += word.toString()
                else for (index in 0 until word.length - 1) out += word.substring(index, index + 2)
            } else out += singular(word.toString())
            word.setLength(0)
        }
        for (char in text.lowercase()) {
            // Vowel signs in Tamil and Hindi are marks, and part of the word.
            val part = char.isLetterOrDigit() || Character.getType(char).toByte() in MARKS
            if (!part) { flush(); continue }
            val asian = Character.isIdeographic(char.code) || char in '\u3040'..'\u30FF'
            if (word.isNotEmpty() && asian != joined) flush()
            joined = asian
            word.append(char)
        }
        flush()
        return out
    }

    /** "invoices" should find "invoice". Anything cleverer goes wrong in the other languages. */
    private fun singular(word: String): String =
        if (word.length > 4 && word.endsWith('s') && !word.endsWith("ss") && word.all { it in 'a'..'z' }) word.dropLast(1) else word

    private val MARKS = setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK)
}

class SearchPassage(val text: String, /** Unit length, or null while it has not been made yet. */ val vector: FloatArray?)

/** Finds passages by shared words and by meaning, and trusts most what both agree on. */
object PassageSearch {
    private const val K1 = 1.2
    private const val B = 0.75
    private const val FUSION = 60.0
    private const val CANDIDATES = 40

    /** Positions in [passages], best first. Passages with nothing in common are left out. */
    fun rank(question: String, vector: FloatArray?, passages: List<SearchPassage>): List<Int> {
        val scores = HashMap<Int, Double>()
        fun add(order: List<Int>) = order.take(CANDIDATES).forEachIndexed { rank, index ->
            scores[index] = (scores[index] ?: 0.0) + 1.0 / (FUSION + rank + 1)
        }
        add(byWords(question, passages))
        if (vector != null) add(byMeaning(vector, passages))
        return scores.entries.sortedWith(compareByDescending<Map.Entry<Int, Double>> { it.value }.thenBy { it.key }).map { it.key }
    }

    private fun byMeaning(vector: FloatArray, passages: List<SearchPassage>): List<Int> = passages.indices
        .filter { passages[it].vector?.size == vector.size }
        .map { it to dot(vector, passages[it].vector!!) }
        .sortedByDescending { it.second }
        .map { it.first }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        for (index in a.indices) sum += a[index] * b[index]
        return sum
    }

    /** BM25: rare words count more, and long passages get no bonus for being long. */
    private fun byWords(question: String, passages: List<SearchPassage>): List<Int> {
        val wanted = SearchWords.of(question).toSet()
        if (wanted.isEmpty() || passages.isEmpty()) return emptyList()
        val lengths = IntArray(passages.size)
        val counts = passages.mapIndexed { index, passage ->
            val words = SearchWords.of(passage.text)
            lengths[index] = words.size
            words.filter(wanted::contains).groupingBy { it }.eachCount()
        }
        val average = lengths.average().coerceAtLeast(1.0)
        val weight = wanted.associateWith { word ->
            val holders = counts.count { word in it }
            ln(1 + (passages.size - holders + .5) / (holders + .5))
        }
        return passages.indices.map { index ->
            index to counts[index].entries.sumOf { (word, count) ->
                weight.getValue(word) * count * (K1 + 1) / (count + K1 * (1 - B + B * lengths[index] / average))
            }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }
}

object DocumentQuestion {
    /** Questions about the whole file cannot be answered from the few best-matching passages. */
    fun wantsOverview(question: String): Boolean = OVERVIEW.containsMatchIn(question)

    /** [count] positions spread evenly over [total], always with the beginning and the end. */
    fun spread(total: Int, count: Int): List<Int> = when {
        total <= count -> (0 until total).toList()
        count <= 1 -> listOf(0)
        else -> List(count) { (it.toLong() * (total - 1) / (count - 1)).toInt() }
    }

    private val OVERVIEW = Regex(
        listOf(
            "summar", "overview", "key points", "main (points|idea|topic)", "tl;?dr", "what('s| is| does) (this|the) .{0,20}(about|say)",
            "zusammenfass", "fasse .{0,40}zusammen", "worum geht", "überblick",
            "resum", "de qué (trata|va)", "résum", "synthèse", "de quoi (parle|traite)",
            "सारांश", "संक्षेप", "किस बारे में", "要約", "まとめ", "概要", "何について",
            "кратк", "резюм", "о чём", "о чем", "перескаж", "சுருக்க", "எதைப் பற்றி"
        ).joinToString("|"), RegexOption.IGNORE_CASE
    )
}

/** A passage chosen for an answer, with where it came from. */
data class FoundPassage(val documentId: String, val documentName: String, val position: Int, val place: String?, val text: String)
