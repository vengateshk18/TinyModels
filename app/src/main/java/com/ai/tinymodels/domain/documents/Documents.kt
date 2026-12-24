package com.ai.tinymodels.domain.documents

/** The kinds of file a chat can read. [key] is stored and must never change. */
enum class DocumentFormat(val key: String, private val extensions: Set<String>, private val types: Set<String>) {
    PDF("pdf", setOf("pdf"), setOf("application/pdf")),
    WORD("docx", setOf("docx", "docm", "dotx"), setOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document")),
    EXCEL("xlsx", setOf("xlsx", "xlsm", "xltx"), setOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")),
    POWERPOINT("pptx", setOf("pptx", "pptm", "ppsx"), setOf("application/vnd.openxmlformats-officedocument.presentationml.presentation")),
    OPEN_TEXT("odt", setOf("odt", "ott"), setOf("application/vnd.oasis.opendocument.text")),
    OPEN_SHEET("ods", setOf("ods", "ots"), setOf("application/vnd.oasis.opendocument.spreadsheet")),
    OPEN_SLIDES("odp", setOf("odp", "otp"), setOf("application/vnd.oasis.opendocument.presentation")),
    EPUB("epub", setOf("epub"), setOf("application/epub+zip")),
    RTF("rtf", setOf("rtf"), setOf("application/rtf", "text/rtf")),
    HTML("html", setOf("html", "htm", "xhtml"), setOf("text/html", "application/xhtml+xml")),
    CSV("csv", setOf("csv", "tsv", "tab"), setOf("text/csv", "text/comma-separated-values", "text/tab-separated-values")),
    MARKDOWN("md", setOf("md", "markdown", "mdx", "rst"), setOf("text/markdown", "text/x-markdown")),
    TEXT(
        "txt",
        setOf("txt", "text", "log", "json", "jsonl", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "properties", "tex", "srt",
            "vtt", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "h", "cpp", "hpp", "cc", "cs", "go", "rs", "rb", "php",
            "swift", "sh", "sql", "css", "gradle", "r", "lua", "dart", "scala", "ics", "vcf", "eml"),
        setOf("application/json", "application/xml", "application/x-yaml")
    );

    companion object {
        /** Old binary Office files; they have to be saved in the newer format first. */
        private val old = setOf("doc", "xls", "ppt", "dot", "xlt", "pps")

        fun isOldOffice(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in old

        /** Null when the app cannot read this kind of file. The name is more reliable than the type apps report. */
        fun of(name: String, type: String?): DocumentFormat? {
            val extension = name.substringAfterLast('.', "").lowercase()
            if (extension in old) return null
            entries.firstOrNull { extension in it.extensions }?.let { return it }
            val plain = type?.substringBefore(';')?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { plain in it.types } ?: TEXT.takeIf { plain.startsWith("text/") }
        }

        fun from(key: String): DocumentFormat? = entries.firstOrNull { it.key == key }
    }
}

/**
 * A stretch of text from one place in a document. [place] says where in a form that can be shown in
 * any language: "page:3", "slide:2", "sheet:Sales" or "part:Introduction".
 */
data class DocumentSection(val place: String?, val text: String, /** One table row per line. */ val rows: Boolean = false)

enum class DocumentProblem { UNSUPPORTED, OLD_OFFICE, PROTECTED, DAMAGED, EMPTY, NO_TEXT_LAYER, NOT_TEXT, TOO_LARGE, NO_SPACE, FAILED }

class UnreadableDocument(val problem: DocumentProblem, cause: Throwable? = null) : Exception(problem.name, cause)
