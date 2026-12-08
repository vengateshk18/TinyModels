package com.ai.tinymodels.feature.discover

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import okio.BufferedSink
import okio.BufferedSource

internal const val MIN_PDF_ZOOM = 1f
internal const val MAX_PDF_ZOOM = 3f
private const val MAX_PDF_BYTES = 48L * 1024 * 1024
private const val PDF_COPY_CHUNK_BYTES = 16_384L

internal fun pdfZoom(scale: Float, factor: Float): Float =
    (scale * factor).coerceIn(MIN_PDF_ZOOM, MAX_PDF_ZOOM)

internal fun pdfPageIndex(value: Float, pageCount: Int): Int =
    value.roundToInt().coerceIn(0, (pageCount - 1).coerceAtLeast(0))

internal fun copyPaperPdf(
    source: BufferedSource,
    sink: BufferedSink,
    expectedBytes: Long,
    checkActive: () -> Unit,
    onProgress: (Float?) -> Unit
) {
    if (expectedBytes > MAX_PDF_BYTES) throw IOException("PDF exceeds the reader size limit")
    onProgress(if (expectedBytes > 0) 0f else null)
    checkActive()
    if (!source.request(5) || source.peek().readUtf8(5) != "%PDF-") throw IOException("Invalid PDF")

    var copied = 0L
    while (true) {
        checkActive()
        if (source.exhausted()) break
        val chunk = minOf(MAX_PDF_BYTES - copied, PDF_COPY_CHUNK_BYTES)
        if (chunk <= 0) throw IOException("PDF exceeds the reader size limit")
        copied += source.read(sink.buffer, chunk)
        sink.emitCompleteSegments()
        if (expectedBytes > 0) onProgress((copied.toFloat() / expectedBytes).coerceAtMost(1f))
    }
    checkActive()
}


// A selected share target can open the URI after the reader or its download is gone.
internal fun stagePaperPdfShare(download: File, shares: File): File {
    shares.mkdirs()
    val expiry = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
    shares.listFiles { entry -> entry.isDirectory && entry.lastModified() < expiry }
        ?.forEach { it.deleteRecursively() }
    val directory = Files.createTempDirectory(shares.toPath(), "share-").toFile()
    return try {
        download.copyTo(File(directory, download.name))
    } catch (failure: IOException) {
        directory.deleteRecursively()
        throw failure
    }
}
