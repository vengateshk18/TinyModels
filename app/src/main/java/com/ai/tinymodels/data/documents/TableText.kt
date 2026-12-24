package com.ai.tinymodels.data.documents

/** Writes table rows so that each one makes sense alone: "Name: Tea; Price: 3". */
internal class TableText(private val out: SectionWriter) {
    private var header: List<String?>? = null
    private var first: List<String?>? = null

    fun row(cells: List<String?>) {
        val row = cells.map { it?.replace(BREAKS, " ")?.trim()?.takeIf(String::isNotEmpty) }
        if (row.all { it == null }) return
        when {
            first == null -> {
                first = row
                if (looksLikeHeader(row)) header = row else write(row)
            }
            else -> write(row)
        }
    }

    /** A table with only one row has no header after all. */
    fun finish() {
        if (header != null && !written) first?.let { out.line(it.filterNotNull().joinToString("; ")) }
        header = null
        first = null
        written = false
    }

    private var written = false

    private fun write(row: List<String?>) {
        written = true
        val names = header
        out.line(row.mapIndexedNotNull { index, cell ->
            val name = names?.getOrNull(index)
            when {
                cell == null -> null
                name == null -> cell
                else -> "$name: $cell"
            }
        }.joinToString("; "))
    }

    private fun looksLikeHeader(row: List<String?>): Boolean {
        val names = row.filterNotNull()
        return names.size >= 2 && names.distinct().size == names.size && names.none { NUMBER.matches(it) || it.length > 80 }
    }

    private companion object {
        val BREAKS = Regex("[\\r\\n\\t]+")
        val NUMBER = Regex("""[-+(]?[$€£₹¥]?\s?[\d.,:/\-]+\s?[%)]?""")
    }
}

internal object Csv {
    fun read(text: String, out: SectionWriter) {
        out.start(null, rows = true)
        val table = TableText(out)
        parse(text, separator(text)).forEach(table::row)
        table.finish()
    }

    /** The separator that splits the first lines most evenly. */
    private fun separator(text: String): Char {
        val lines = parse(text.take(20_000), null).take(12).map { it.single() }.filter(String::isNotBlank)
        return SEPARATORS.maxBy { separator ->
            val counts = lines.map { line -> outsideQuotes(line, separator) }
            val least = counts.minOrNull() ?: 0
            // A comma inside numbers appears in some lines only; a separator is in every line.
            if (least == 0) counts.sum().coerceAtMost(1) else 1_000 + least - (counts.max() - least) * 10
        }
    }

    private fun outsideQuotes(line: String, separator: Char): Int {
        var quoted = false
        return line.count { char ->
            if (char == '"') quoted = !quoted
            char == separator && !quoted
        }
    }

    /** With no [separator] each row comes back as one cell with its quotes kept. */
    private fun parse(text: String, separator: Char?): Sequence<List<String>> = sequence {
        val row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < text.length) {
            val char = text[index++]
            when {
                char == '"' && separator == null -> { quoted = !quoted; cell.append(char) }
                quoted && char == '"' && text.getOrNull(index) == '"' -> { cell.append('"'); index++ }
                quoted && char == '"' -> quoted = false
                quoted -> cell.append(char)
                char == '"' && cell.isBlank() -> { cell.setLength(0); quoted = true }
                char == separator -> { row += cell.toString(); cell.setLength(0) }
                char == '\r' -> Unit
                char == '\n' -> {
                    row += cell.toString()
                    cell.setLength(0)
                    yield(row.toList())
                    row.clear()
                }
                else -> cell.append(char)
            }
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row += cell.toString()
            yield(row.toList())
        }
    }

    private val SEPARATORS = listOf(',', ';', '\t', '|')
}
