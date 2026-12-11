package com.ai.tinymodels.feature.discover

private val pdfQuerySpaces = Regex("\\s+")

/** Converts a typed, one-based page number into a page index, or null when that page does not exist. */
internal fun parsePdfPageJump(input: String, pageCount: Int): Int? {
    val page = input.trim().takeIf { it.length <= 6 }?.toIntOrNull() ?: return null
    return (page - 1).takeIf { it in 0 until pageCount }
}

/** Normalizes a reader search; one character would match almost every line of a paper. */
internal fun pdfSearchQuery(input: String): String? =
    input.trim().replace(pdfQuerySpaces, " ").takeIf { it.length >= 2 }

/** One highlighted occurrence: [index] is its position among the matches on [page]. */
internal data class PdfMatch(val page: Int, val index: Int)

/** Search results in reading order with a wrapping selection. */
internal data class PdfSearchCursor(val matches: List<PdfMatch>, val selected: Int) {
    val current: PdfMatch? get() = matches.getOrNull(selected)
    val total: Int get() = matches.size
    val position: Int get() = if (matches.isEmpty()) 0 else selected + 1

    fun next(): PdfSearchCursor =
        if (matches.isEmpty()) this else copy(selected = (selected + 1) % matches.size)

    fun previous(): PdfSearchCursor =
        if (matches.isEmpty()) this else copy(selected = (selected - 1 + matches.size) % matches.size)

    fun onPage(page: Int): List<PdfMatch> = matches.filter { it.page == page }

    companion object {
        /** Starts at the first match on or after [fromPage], wrapping to the first match in the paper. */
        fun start(matches: List<PdfMatch>, fromPage: Int): PdfSearchCursor {
            val ordered = matches.sortedWith(compareBy(PdfMatch::page, PdfMatch::index))
            val first = ordered.indexOfFirst { it.page >= fromPage }.takeIf { it >= 0 } ?: 0
            return PdfSearchCursor(ordered, first)
        }
    }
}

/** Where a reader left a paper; the page on screen counts as read. */
internal data class PdfReadingPosition(val page: Int, val pageCount: Int) {
    val progress: Float get() = if (pageCount <= 0) 0f else ((page + 1).toFloat() / pageCount).coerceIn(0f, 1f)
    val started: Boolean get() = pageCount > 0
    val finished: Boolean get() = pageCount > 0 && page >= pageCount - 1
}
