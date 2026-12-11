package com.ai.tinymodels.feature.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfReaderToolsTest {
    @Test
    fun `typed page numbers are one based and must exist`() {
        assertEquals(0, parsePdfPageJump("1", 12))
        assertEquals(11, parsePdfPageJump(" 12 ", 12))
        assertNull(parsePdfPageJump("13", 12))
        assertNull(parsePdfPageJump("0", 12))
        assertNull(parsePdfPageJump("two", 12))
        assertNull(parsePdfPageJump("", 12))
        assertNull(parsePdfPageJump("99999999999", 12))
    }

    @Test
    fun `search queries need two visible characters and collapse spaces`() {
        assertNull(pdfSearchQuery(" a "))
        assertEquals("small model", pdfSearchQuery("  small   model "))
    }

    @Test
    fun `search cursor starts at the first match on or after the reading page`() {
        val cursor = PdfSearchCursor.start(
            listOf(PdfMatch(1, 0), PdfMatch(4, 0), PdfMatch(4, 1), PdfMatch(9, 0)),
            fromPage = 3
        )
        assertEquals(PdfMatch(4, 0), cursor.current)
        assertEquals("2 / 4", "${cursor.position} / ${cursor.total}")
    }

    @Test
    fun `search cursor wraps in both directions`() {
        val matches = listOf(PdfMatch(1, 0), PdfMatch(4, 0))
        val last = PdfSearchCursor.start(matches, fromPage = 7)
        assertEquals(PdfMatch(1, 0), last.current)
        assertEquals(PdfMatch(4, 0), last.next().next().previous().current)
        assertEquals(PdfMatch(4, 0), last.previous().current)
    }

    @Test
    fun `an empty search has no current match`() {
        val cursor = PdfSearchCursor.start(emptyList(), fromPage = 0)
        assertNull(cursor.current)
        assertEquals(0, cursor.position)
        assertNull(cursor.next().current)
    }

    @Test
    fun `reading progress counts the open page as read`() {
        assertEquals(.5f, PdfReadingPosition(4, 10).progress)
        assertEquals(1f, PdfReadingPosition(9, 10).progress)
        assertTrue(PdfReadingPosition(9, 10).finished)
        assertFalse(PdfReadingPosition(0, 0).started)
        assertTrue(PdfReadingPosition(0, 10).started)
    }
}
