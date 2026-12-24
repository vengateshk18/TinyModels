package com.ai.tinymodels.data.documents

import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.UnreadableDocument
import java.io.File
import java.net.URLDecoder

/** Reads the words of a web page. Forgiving, because real pages are rarely well formed. */
internal object HtmlReader {
    fun read(html: String, out: SectionWriter) {
        val line = StringBuilder()
        var heading: StringBuilder? = null
        var cells = 0
        var index = 0

        fun flush() {
            val text = line.toString().replace(SPACES, " ").trim()
            line.setLength(0)
            cells = 0
            if (text.isNotEmpty()) out.line(text)
        }

        fun add(text: String) {
            (heading ?: line).append(decode(text).replace('\n', ' ').replace('\r', ' '))
        }

        while (index < html.length) {
            val open = html.indexOf('<', index)
            if (open < 0) { add(html.substring(index)); break }
            if (open > index) add(html.substring(index, open))
            if (html.startsWith("<!--", open)) {
                index = html.indexOf("-->", open + 4).let { if (it < 0) html.length else it + 3 }
                continue
            }
            val next = html.getOrNull(open + 1)
            if (next == null || !(next.isLetter() || next == '/' || next == '!' || next == '?')) {
                add("<")
                index = open + 1
                continue
            }
            val close = html.indexOf('>', open).let { if (it < 0) html.length - 1 else it }
            val tag = html.substring(open + 1, close)
            index = close + 1
            val closing = tag.startsWith("/")
            val name = tag.removePrefix("/").takeWhile(Char::isLetterOrDigit).lowercase()
            when {
                name in SILENT && !closing && !tag.endsWith("/") -> {
                    val end = html.indexOf("</$name", index, ignoreCase = true)
                    index = if (end < 0) html.length else html.indexOf('>', end).let { if (it < 0) html.length else it + 1 }
                }
                name in HEADINGS -> if (closing) {
                    heading?.toString()?.replace(SPACES, " ")?.trim()?.takeIf(String::isNotEmpty)?.let { out.start("part:$it") }
                    heading = null
                } else {
                    flush()
                    heading = StringBuilder()
                }
                name == "td" || name == "th" -> if (!closing && cells++ > 0) line.append(" | ")
                name in BLOCKS -> if (heading == null) flush() else heading?.append(' ')
            }
        }
        flush()
    }

    private val SPACES = Regex("[\\s\\u00A0]+")
    private val SILENT = setOf("script", "style", "head", "noscript", "svg", "template", "iframe", "math")
    private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val BLOCKS = setOf("p", "div", "br", "li", "ul", "ol", "tr", "table", "section", "article", "blockquote", "pre", "hr",
        "dt", "dd", "figcaption", "header", "footer", "nav", "main", "aside", "body", "html", "title", "option", "form")

    private val ENTITY = Regex("&(#x?[0-9a-fA-F]{1,7}|[a-zA-Z]{2,8});")
    private val NAMES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "mdash" to "—",
        "ndash" to "–", "hellip" to "…", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "copy" to "©", "reg" to "®",
        "trade" to "™", "euro" to "€", "pound" to "£", "yen" to "¥", "cent" to "¢", "deg" to "°", "plusmn" to "±", "times" to "×",
        "divide" to "÷", "middot" to "·", "bull" to "•", "laquo" to "«", "raquo" to "»", "sect" to "§", "para" to "¶", "shy" to "",
        "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß", "eacute" to "é",
        "egrave" to "è", "ecirc" to "ê", "agrave" to "à", "acirc" to "â", "ccedil" to "ç", "ntilde" to "ñ", "aacute" to "á",
        "iacute" to "í", "oacute" to "ó", "uacute" to "ú", "iexcl" to "¡", "iquest" to "¿", "ensp" to " ", "emsp" to " ", "thinsp" to " ")

    fun decode(text: String): String = if ('&' !in text) text else ENTITY.replace(text) { match ->
        val name = match.groupValues[1]
        val code = when {
            name.startsWith("#x", ignoreCase = true) -> name.drop(2).toIntOrNull(16)
            name.startsWith("#") -> name.drop(1).toIntOrNull()
            else -> return@replace NAMES[name] ?: match.value
        }
        if (code != null && Character.isValidCodePoint(code) && code != 0) String(Character.toChars(code)) else ""
    }
}

/** An e-book is a zip of web pages with a reading order. */
internal class EpubReader(private val file: File) {
    fun read(out: SectionWriter) = ZipParts(file).use { parts ->
        var book: String? = null
        parts.require("META-INF/container.xml", object : XmlHandler() {
            override fun start(name: String, attribute: (String) -> String?) {
                if (name == "rootfile" && book == null) book = attribute("full-path")
            }
        })
        val path = book ?: throw UnreadableDocument(DocumentProblem.DAMAGED)
        val files = mutableMapOf<String, String>()
        val order = mutableListOf<String>()
        parts.require(path, object : XmlHandler() {
            override fun start(name: String, attribute: (String) -> String?) {
                if (name == "item") attribute("id")?.let { id -> attribute("href")?.let { files[id] = it } }
                if (name == "itemref") attribute("idref")?.let(order::add)
            }
        })
        if (parts.has("META-INF/encryption.xml") && parts.has("META-INF/rights.xml")) {
            throw UnreadableDocument(DocumentProblem.PROTECTED)
        }
        val folder = path.substringBeforeLast('/', "")
        order.mapNotNull(files::get).forEach { link ->
            val name = OfficeReader.resolve(folder, URLDecoder.decode(link.substringBefore('#').replace("+", "%2B"), "UTF-8"))
            parts.open(name) { it.readBytes() }?.let { bytes ->
                out.start(null)
                HtmlReader.read(DocumentReaders.decode(bytes), out)
            }
        }
    }
}
