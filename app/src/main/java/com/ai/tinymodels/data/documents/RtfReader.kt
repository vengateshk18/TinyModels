package com.ai.tinymodels.data.documents

import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.UnreadableDocument
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** Rich Text Format: plain characters mixed with backslash commands and nested groups. */
internal class RtfReader(bytes: ByteArray) {
    private val source = String(bytes, Charsets.ISO_8859_1)
    private var charset: Charset = Charset.forName("windows-1252")
    private val text = StringBuilder()
    /** Accented letters arrive byte by byte, and some languages need two bytes for one letter. */
    private val pending = ByteArrayOutputStream()

    private data class Group(val hidden: Boolean, val skipAfterUnicode: Int)

    fun read(out: SectionWriter) {
        if (!source.startsWith("{\\rtf")) throw UnreadableDocument(DocumentProblem.DAMAGED)
        val groups = ArrayDeque<Group>()
        var group = Group(hidden = false, skipAfterUnicode = 1)
        var skip = 0
        var index = 0
        while (index < source.length) {
            when (val char = source[index]) {
                '{' -> { flush(); groups.addLast(group); index++ }
                '}' -> { flush(); group = groups.removeLastOrNull() ?: group; index++ }
                '\r', '\n' -> index++
                '\\' -> {
                    val next = source.getOrNull(index + 1) ?: break
                    when {
                        next == '\'' -> {
                            val code = source.substring(index + 2, minOf(index + 4, source.length)).toIntOrNull(16)
                            index += 4
                            if (skip > 0) skip-- else if (code != null && !group.hidden) pending.write(code)
                        }
                        next.isLetter() -> {
                            var end = index + 1
                            while (end < source.length && source[end].isLetter()) end++
                            val word = source.substring(index + 1, end)
                            val from = end
                            if (source.getOrNull(end) == '-') end++
                            while (end < source.length && source[end].isDigit()) end++
                            val number = source.substring(from, end).toIntOrNull()
                            if (source.getOrNull(end) == ' ') end++
                            index = end
                            when (word) {
                                "u" -> {
                                    flush()
                                    if (!group.hidden && number != null) text.append((number and 0xFFFF).toChar())
                                    skip = group.skipAfterUnicode
                                }
                                "uc" -> group = group.copy(skipAfterUnicode = number ?: 1)
                                "ansicpg" -> charset = runCatching { Charset.forName("windows-$number") }.getOrDefault(charset)
                                "bin" -> index += number ?: 0
                                in HIDDEN -> group = group.copy(hidden = true)
                                else -> if (!group.hidden) SYMBOLS[word]?.let { flush(); text.append(it) }
                            }
                        }
                        else -> {
                            index += 2
                            when (next) {
                                '*' -> group = group.copy(hidden = true)
                                '~' -> if (!group.hidden) add(' ')
                                '_' -> if (!group.hidden) add('-')
                                '\\', '{', '}' -> if (!group.hidden) add(next)
                            }
                        }
                    }
                }
                else -> {
                    if (skip > 0) skip-- else if (!group.hidden) add(char)
                    index++
                }
            }
        }
        flush()
        out.lines(text.toString())
    }

    private fun add(char: Char) {
        flush()
        text.append(char)
    }

    private fun flush() {
        if (pending.size() == 0) return
        text.append(String(pending.toByteArray(), charset))
        pending.reset()
    }

    private companion object {
        val HIDDEN = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "themedata", "listtable",
            "listoverridetable", "revtbl", "rsidtbl", "generator", "datastore", "xmlnstbl", "fldinst")
        val SYMBOLS = mapOf("par" to "\n", "line" to "\n", "sect" to "\n", "page" to "\n", "row" to "\n", "tab" to "\t", "cell" to " | ",
            "emdash" to "—", "endash" to "–", "bullet" to "•", "lquote" to "‘", "rquote" to "’", "ldblquote" to "“", "rdblquote" to "”")
    }
}
