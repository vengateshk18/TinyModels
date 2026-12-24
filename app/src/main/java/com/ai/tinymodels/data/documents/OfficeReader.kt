package com.ai.tinymodels.data.documents

import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.UnreadableDocument
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Word, Excel and PowerPoint files: zip archives of XML. */
internal class OfficeReader(private val file: File) {
    fun word(out: SectionWriter) = ZipParts(file).use { parts ->
        parts.require("word/document.xml", WordText(out))
        for (extra in listOf("word/footnotes.xml", "word/endnotes.xml")) {
            out.start(null)
            parts.xml(extra, WordText(out))
        }
    }

    fun powerPoint(out: SectionWriter) = ZipParts(file).use { parts ->
        val order = mutableListOf<String>()
        parts.require("ppt/presentation.xml", object : XmlHandler() {
            override fun start(name: String, attribute: (String) -> String?) {
                if (name == "sldId") relation(attribute)?.let(order::add)
            }
        })
        val links = links(parts, "ppt/presentation.xml")
        order.mapNotNull(links::get).forEachIndexed { index, slide ->
            out.start("slide:${index + 1}")
            parts.xml(slide, SlideText(out))
            links(parts, slide).values.filter { "/notesSlides/" in it }.forEach { parts.xml(it, SlideText(out)) }
        }
    }

    fun excel(out: SectionWriter) = ZipParts(file).use { parts ->
        val sheets = mutableListOf<Pair<String, String>>()
        var from1904 = false
        parts.require("xl/workbook.xml", object : XmlHandler() {
            override fun start(name: String, attribute: (String) -> String?) {
                if (name == "workbookPr") from1904 = attribute("date1904") in setOf("1", "true")
                if (name == "sheet") relation(attribute)?.let { sheets += attribute("name").orEmpty() to it }
            }
        })
        val links = links(parts, "xl/workbook.xml")
        val shared = SharedText().also { parts.xml("xl/sharedStrings.xml", it) }.values
        val dates = DateStyles().also { parts.xml("xl/styles.xml", it) }.result()
        for ((name, id) in sheets) {
            val path = links[id] ?: continue
            out.start("sheet:$name", rows = true)
            val table = TableText(out)
            parts.xml(path, SheetRows(shared, dates, from1904, table::row))
            table.finish()
        }
    }

    /** Where each link id of [part] leads, as a path inside the archive. */
    private fun links(parts: ZipParts, part: String): Map<String, String> {
        val folder = part.substringBeforeLast('/')
        val found = mutableMapOf<String, String>()
        parts.xml("$folder/_rels/${part.substringAfterLast('/')}.rels", object : XmlHandler() {
            override fun start(name: String, attribute: (String) -> String?) {
                if (name != "Relationship" || attribute("TargetMode") == "External") return
                val target = attribute("Target") ?: return
                found[attribute("Id") ?: return] = resolve(folder, target)
            }
        })
        return found
    }

    companion object {
        fun resolve(folder: String, target: String): String {
            val path = if (target.startsWith("/")) target else "$folder/$target"
            val out = ArrayDeque<String>()
            path.split('/').forEach { piece ->
                when (piece) {
                    "", "." -> Unit
                    ".." -> out.removeLastOrNull()
                    else -> out.addLast(piece)
                }
            }
            return out.joinToString("/")
        }
    }
}

private fun relation(attribute: (String) -> String?): String? = attribute(RELATION) ?: attribute("id")

/** The link to another part. Slides also have a plain "id", which is only a number. */
private const val RELATION = "r:id"

/** Paragraphs become lines, table rows become "a | b", and headings start a new section. */
private class WordText(private val out: SectionWriter) : XmlHandler() {
    private val paragraph = StringBuilder()
    private val rows = ArrayDeque<MutableList<String>>()
    private val cells = ArrayDeque<StringBuilder>()
    private var inText = false
    private var heading = false
    private var copies = 0

    override fun start(name: String, attribute: (String) -> String?) {
        // Newer drawings carry a second copy of their text for old versions of Word.
        if (name == "Fallback" || copies > 0) { copies++; return }
        when (name) {
            "t" -> inText = true
            "tab" -> if (inRun) paragraph.append('\t')
            "br", "cr" -> paragraph.append('\n')
            "noBreakHyphen" -> paragraph.append('-')
            "r" -> inRun = true
            "p" -> heading = false
            "pStyle" -> heading = attribute("val")?.let(HEADING::containsMatchIn) == true
            "tr" -> rows.addLast(mutableListOf())
            "tc" -> cells.addLast(StringBuilder())
        }
    }

    private var inRun = false

    override fun text(value: String) {
        if (inText && copies == 0) paragraph.append(value)
    }

    override fun end(name: String) {
        if (copies > 0) { copies--; return }
        when (name) {
            "t" -> inText = false
            "r" -> inRun = false
            "p" -> {
                val text = paragraph.toString()
                paragraph.setLength(0)
                when {
                    text.isBlank() -> Unit
                    cells.isNotEmpty() -> addToCell(text)
                    heading -> out.start("part:$text")
                    else -> out.lines(text)
                }
            }
            "tc" -> cells.removeLastOrNull()?.let { rows.lastOrNull()?.add(it.toString()) }
            "tr" -> rows.removeLastOrNull()?.let { row ->
                val line = row.joinToString(" | ") { it.trim() }
                if (row.all(String::isBlank)) return@let
                if (cells.isNotEmpty()) addToCell(line) else out.line(line)
            }
        }
    }

    private fun addToCell(text: String) {
        cells.last().apply { if (isNotEmpty()) append(' ') }.append(text.replace('\n', ' '))
    }

    private companion object {
        // Style names follow the language Word was installed in.
        val HEADING = Regex("^(heading|title|berschrift|titre|t[ií]tulo|titel|kop)", RegexOption.IGNORE_CASE)
    }
}

private class SlideText(private val out: SectionWriter) : XmlHandler() {
    private val paragraph = StringBuilder()
    private var inText = false

    override fun start(name: String, attribute: (String) -> String?) {
        if (name == "t") inText = true
        if (name == "br") paragraph.append('\n')
    }

    override fun text(value: String) {
        if (inText) paragraph.append(value)
    }

    override fun end(name: String) {
        if (name == "t") inText = false
        if (name == "p") {
            if (paragraph.isNotBlank()) out.lines(paragraph.toString())
            paragraph.setLength(0)
        }
    }
}

/** The text table most cells point into. */
private class SharedText : XmlHandler() {
    val values = ArrayList<String>()
    private val item = StringBuilder()
    private var inText = false
    private var reading = false
    private var used = 0L

    override fun start(name: String, attribute: (String) -> String?) {
        when (name) {
            "si" -> item.setLength(0)
            "rPh" -> reading = true // How to pronounce Japanese text, not part of it.
            "t" -> inText = !reading
        }
    }

    override fun text(value: String) {
        if (inText) item.append(value)
    }

    override fun end(name: String) {
        when (name) {
            "t" -> inText = false
            "rPh" -> reading = false
            "si" -> {
                used += item.length
                if (used > MAX_SHARED_CHARS) throw UnreadableDocument(DocumentProblem.TOO_LARGE)
                values += item.toString()
            }
        }
    }

    private companion object {
        const val MAX_SHARED_CHARS = 16L * 1024 * 1024
    }
}

/** Dates are stored as plain numbers; only the cell's style says so. */
private class DateStyles : XmlHandler() {
    private val custom = mutableMapOf<Int, Boolean>()
    private val styles = mutableListOf<Int>()
    private var inCells = false

    override fun start(name: String, attribute: (String) -> String?) {
        when (name) {
            "numFmt" -> attribute("numFmtId")?.toIntOrNull()?.let { custom[it] = isDate(attribute("formatCode").orEmpty()) }
            "cellXfs" -> inCells = true
            "xf" -> if (inCells) styles += attribute("numFmtId")?.toIntOrNull() ?: 0
        }
    }

    override fun end(name: String) {
        if (name == "cellXfs") inCells = false
    }

    fun result(): Set<Int> = styles.indices.filterTo(mutableSetOf()) { index ->
        val format = styles[index]
        custom[format] ?: (format in 14..22 || format in 27..36 || format in 45..47 || format in 50..58)
    }

    private fun isDate(format: String): Boolean =
        format.substringBefore(';').replace(LITERAL, "").any { it.lowercaseChar() in "ymdhs" } && !format.equals("General", true)

    private companion object {
        val LITERAL = Regex("\"[^\"]*\"|\\\\.|\\[[^\\]]*]|_.|General", RegexOption.IGNORE_CASE)
    }
}

private class SheetRows(
    private val shared: List<String>,
    private val dates: Set<Int>,
    private val from1904: Boolean,
    private val onRow: (List<String?>) -> Unit
) : XmlHandler() {
    private val row = ArrayList<String?>()
    private val value = StringBuilder()
    private var column = 0
    private var type: String? = null
    private var style = 0
    private var inValue = false

    override fun start(name: String, attribute: (String) -> String?) {
        when (name) {
            "row" -> { row.clear(); column = 0 }
            "c" -> {
                column = attribute("r")?.let(::columnOf) ?: column
                type = attribute("t")
                style = attribute("s")?.toIntOrNull() ?: 0
                value.setLength(0)
            }
            "v", "t" -> inValue = true
        }
    }

    override fun text(value: String) {
        if (inValue) this.value.append(value)
    }

    override fun end(name: String) {
        when (name) {
            "v", "t" -> inValue = false
            "c" -> {
                if (column < MAX_COLUMNS && value.isNotEmpty()) {
                    while (row.size <= column) row += null
                    row[column] = shown(value.toString())
                }
                column++
            }
            "row" -> onRow(row.toList())
        }
    }

    private fun shown(raw: String): String? = when (type) {
        "s" -> raw.trim().toIntOrNull()?.let(shared::getOrNull)
        "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
        "str", "inlineStr", "e", "d" -> raw
        else -> raw.trim().toBigDecimalOrNull()?.let { if (style in dates) date(it) else plain(it) } ?: raw
    }

    private fun plain(number: BigDecimal): String = number.round(MathContext(15)).stripTrailingZeros().toPlainString()

    private fun date(serial: BigDecimal): String {
        val minutes = (serial.toDouble() * MINUTES_PER_DAY).let(Math::round)
        val moment = LocalDateTime.of(1899, 12, 30, 0, 0).plusDays(if (from1904) 1462 else 0).plus(minutes, ChronoUnit.MINUTES)
        val time = "%02d:%02d".format(java.util.Locale.ROOT, moment.hour, moment.minute)
        return when {
            serial < BigDecimal.ONE -> time
            minutes % MINUTES_PER_DAY == 0L -> moment.toLocalDate().toString()
            else -> "${moment.toLocalDate()} $time"
        }
    }

    /** "C12" is the third column. */
    private fun columnOf(cell: String): Int {
        var index = 0
        for (char in cell) {
            if (char !in 'A'..'Z') break
            index = index * 26 + (char - 'A' + 1)
        }
        return (index - 1).coerceAtLeast(0)
    }

    private companion object {
        const val MINUTES_PER_DAY = 1440L
        const val MAX_COLUMNS = 512
    }
}
