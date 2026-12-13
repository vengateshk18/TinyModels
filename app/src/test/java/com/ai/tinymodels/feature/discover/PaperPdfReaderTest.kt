package com.ai.tinymodels.feature.discover

import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CancellationException
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PaperPdfReaderTest {
    @Test
    fun `page picker rounds and clamps to available pages`() {
        assertEquals(3, pdfPageIndex(2.7f, 6))
        assertEquals(2, pdfPageIndex(7f, 3))
        assertEquals(0, pdfPageIndex(-1f, 3))
    }

    @Test
    fun `pinch zoom applies the gesture factor within the supported range`() {
        assertEquals(1.5f, pdfZoom(1f, 1.5f))
        assertEquals(3f, pdfZoom(2f, 2f))
        assertEquals(1f, pdfZoom(1.5f, .2f))
    }

    @Test
    fun `known download length reports progress across reads`() {
        val input = pdfBytes()
        val target = Buffer()
        val progress = mutableListOf<Float?>()
        copy(input, target, input.size, progress::add)

        assertEquals(32_768L, target.size)
        assertEquals(listOf(0f, .5f, 1f), progress)
    }

    @Test
    fun `unknown download length reports indeterminate progress`() {
        val input = pdfBytes()
        val progress = mutableListOf<Float?>()
        copy(input, Buffer(), -1, progress::add)

        assertEquals(listOf<Float?>(null), progress)
    }

    @Test
    fun `cancellation stops the PDF copy before it completes`() {
        val input = pdfBytes()
        val target = Buffer()
        var active = true
        assertThrows(CancellationException::class.java) {
            copy(input, target, input.size, { if (it == .5f) active = false }) {
                if (!active) throw CancellationException()
            }
        }

        assertEquals(16_384L, target.size)
    }

    @Test
    fun `declared PDF larger than the cache limit is rejected before copying`() {
        val target = Buffer()
        assertThrows(IOException::class.java) { copy(pdfBytes(), target, 49L * 1024 * 1024) }
        assertEquals(0L, target.size)
    }

    @Test
    fun `invalid PDF magic is rejected before copying`() {
        val target = Buffer()
        assertThrows(IOException::class.java) {
            copy(Buffer().writeUtf8("<html"), target, 5)
        }
        assertEquals(0L, target.size)
    }

    @Test
    fun `shared PDF stays available when its cached download is removed`() {
        val temp = createTempDirectory().toFile()
        try {
            val download = File(temp, "2301.01234.pdf").apply { writeText("%PDF-sample") }
            val shares = File(temp, "shares")
            val shared = stagePaperPdfShare(download, shares)

            check(download.delete())
            assertEquals(download.name, shared.name)
            assertEquals("%PDF-sample", shared.readText())
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun pdfBytes() = Buffer().writeUtf8("%PDF-").write(ByteArray(32_763))

    private fun copy(
        input: Buffer,
        target: Buffer,
        expectedBytes: Long,
        onProgress: (Float?) -> Unit = {},
        checkActive: () -> Unit = {}
    ) = copyPaperPdf(input, target, expectedBytes, checkActive, onProgress)
}
