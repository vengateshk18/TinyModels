package com.ai.tinymodels.feature.chat.voice

/**
 * Converts model markdown into readable plain text for voice captions and TTS.
 * The chat room keeps rendering the original markdown, untouched.
 */
object VoiceTextFormatter {

    private val fencedCode = Regex("""(?s)```.*?```|~~~.*?~~~""")
    private val openFenceToEnd = Regex("""(?s)(?:```|~~~).*$""")
    private val image = Regex("""!\[([^\]]*)]\([^)]*\)""")
    private val link = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val inlineCode = Regex("""`+([^`\n]*)`+""")
    private val htmlTag = Regex("""<[^>]+>""")
    private val heading = Regex("""^\s{0,3}#{1,6}\s+""")
    private val blockquote = Regex("""^\s{0,3}>\s?""")
    private val listMarker = Regex("""^\s{0,3}(?:[-*+]|\d+[.)])\s+""")
    private val horizontalRule = Regex("""^\s{0,3}([-*_])(?:\s*\1){2,}\s*$""")
    private val tableSeparator = Regex(
        """^\s*\|?\s*:?-{3,}:?\s*(?:\|\s*:?-{3,}:?\s*)+\|?\s*$"""
    )
    private val emphasis = Regex("""(\*\*\*|\*\*|\*|___|__|_|~~)""")
    private val escaped = Regex("""\\([\\`*_{}\[\]()#+\-.!])""")
    private val bareUrl = Regex("""https?://\S+""")
    private val horizontalSpace = Regex("""[ \t]{2,}""")
    private val blankLines = Regex("""\n{3,}""")

    fun toPlainText(markdown: String, forSpeech: Boolean = false): String {
        var text = markdown.replace("\r\n", "\n").replace('\r', '\n')
        text = fencedCode.replace(text, "\n")
        text = openFenceToEnd.replace(text, "\n")
        text = image.replace(text) { it.groupValues[1] }
        text = link.replace(text) { it.groupValues[1] }
        text = inlineCode.replace(text) { it.groupValues[1] }
        text = htmlTag.replace(text, "")

        val lines = text.lines().mapNotNull { rawLine ->
            var line = rawLine
            if (horizontalRule.matches(line.trim())) return@mapNotNull null
            if (tableSeparator.matches(line.trim())) return@mapNotNull null
            line = heading.replace(line, "")
            line = blockquote.replace(line, "")
            line = listMarker.replace(line, "")
            line = line.replace('|', ' ')
            line = emphasis.replace(line, "")
            line = escaped.replace(line) { it.groupValues[1] }
            if (forSpeech) line = bareUrl.replace(line, "")
            line = horizontalSpace.replace(line, " ").trim()
            line
        }

        var plain = lines.joinToString("\n").trim()
        plain = blankLines.replace(plain, "\n\n")
        return plain
    }
}

/**
 * Stateful filter for the streamed speech chunks. It keeps code-fence state
 * across chunks so a fenced block is never read aloud, even when the chunker
 * splits it into several chunks.
 */
class SpeechTextFilter {
    private var inFence = false

    fun filter(rawChunk: String): String {
        val out = StringBuilder()
        for (rawLine in rawChunk.lines()) {
            val trimmedStart = rawLine.trimStart()
            if (trimmedStart.startsWith("```") || trimmedStart.startsWith("~~~")) {
                inFence = !inFence
                continue
            }
            if (inFence) continue
            val plain = VoiceTextFormatter.toPlainText(rawLine, forSpeech = true)
            if (plain.isNotBlank()) {
                out.append(plain).append('\n')
            }
        }
        return out.toString().trim()
    }

    fun reset() {
        inFence = false
    }
}
