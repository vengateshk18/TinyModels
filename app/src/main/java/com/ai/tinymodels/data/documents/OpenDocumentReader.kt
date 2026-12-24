package com.ai.tinymodels.data.documents

import java.io.File

/** LibreOffice text, sheets and slides all keep their words in content.xml. */
internal class OpenDocumentReader(private val file: File) {
    fun read(out: SectionWriter) = ZipParts(file).use { it.require("content.xml", Content(out)) }

    private class Content(private val out: SectionWriter) : XmlHandler() {
        private val paragraph = StringBuilder()
        private val cell = StringBuilder()
        private val row = ArrayList<String?>()
        private var table: TableText? = null
        private var inParagraph = false
        private var inCell = false
        private var repeat = 1
        private var slides = 0
        private var skipped = 0

        override fun start(name: String, attribute: (String) -> String?) {
            // Comments and tracked deletions are not part of the document.
            if (skipped > 0 || name == "annotation" || name == "tracked-changes") { skipped++; return }
            when (name) {
                "p", "h" -> inParagraph = true
                "s" -> paragraph.append(" ".repeat((attribute("c")?.toIntOrNull() ?: 1).coerceIn(1, 100)))
                "tab" -> paragraph.append('\t')
                "line-break" -> paragraph.append('\n')
                "page" -> out.start("slide:${++slides}")
                "table" -> if (table == null) {
                    out.start("sheet:" + (attribute("name") ?: ""), rows = true)
                    table = TableText(out)
                }
                "table-row" -> row.clear()
                "table-cell", "covered-table-cell" -> {
                    inCell = true
                    cell.setLength(0)
                    repeat = attribute("number-columns-repeated")?.toIntOrNull() ?: 1
                }
            }
        }

        override fun text(value: String) {
            if (inParagraph && skipped == 0) paragraph.append(value)
        }

        override fun end(name: String) {
            if (skipped > 0) { skipped--; return }
            when (name) {
                "p", "h" -> {
                    inParagraph = false
                    val text = paragraph.toString()
                    paragraph.setLength(0)
                    when {
                        text.isBlank() -> Unit
                        inCell -> cell.apply { if (isNotEmpty()) append(' ') }.append(text)
                        name == "h" -> out.start("part:$text")
                        else -> out.lines(text)
                    }
                }
                "table-cell", "covered-table-cell" -> {
                    inCell = false
                    // An empty tail is stored as thousands of repeated cells.
                    val times = if (cell.isEmpty()) repeat.coerceAtMost(MAX_COLUMNS - row.size) else repeat.coerceAtMost(8)
                    repeat(times.coerceAtLeast(0)) { row += cell.toString().ifEmpty { null } }
                }
                "table-row" -> table?.row(row.toList())
                "table" -> {
                    table?.finish()
                    table = null
                    out.start(null)
                }
            }
        }
    }

    private companion object {
        const val MAX_COLUMNS = 512
    }
}
