package com.ai.tinymodels.domain.usecase.model

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

/**
 * The downloads list must show one row per download, whether it is running
 * right now (WorkManager) or stopped and resumable (Room). Both sources are
 * merged here so the UI never has to reason about which one is authoritative.
 */
class DownloadRowsTest {

    private val workId = UUID.fromString("00000000-0000-0000-0000-000000000001")

    private fun live(
        modelId: String = "m",
        fileName: String = "f.gguf",
        status: DownloadStatus = DownloadStatus.DOWNLOADING,
        progress: Float = 0.25f
    ) = ActiveDownload(
        workId = workId,
        modelId = modelId,
        fileName = fileName,
        status = status,
        progress = progress,
        downloadedBytes = 25L,
        totalBytes = 100L,
        bytesPerSecond = 5L
    )

    private fun db(
        modelId: String = "m",
        fileName: String = "f.gguf",
        status: FileDownloadStatus = FileDownloadStatus.PAUSED,
        sizeBytes: Long = 100L,
        error: String? = null
    ) = DownloadedModelFile(
        modelId = modelId,
        fileName = fileName,
        status = status,
        sizeBytes = sizeBytes,
        localPath = null,
        error = error
    )

    private fun partials(vararg pairs: Pair<String, Long>): (String, String) -> Long {
        val map = pairs.toMap()
        return { modelId, fileName -> map["$modelId/$fileName"] ?: 0L }
    }

    @Test
    fun `a live job is kept as a running row`() {
        val rows = mergeDownloadRows(listOf(live()), emptyList(), partials())

        assertEquals(1, rows.size)
        val row = rows.single()
        assertEquals(DownloadStatus.DOWNLOADING, row.status)
        assertEquals(workId, row.workId)
        assertEquals(0.25f, row.progress)
        assertEquals(5L, row.bytesPerSecond)
    }

    @Test
    fun `a paused file becomes a resumable row with no live job`() {
        val rows = mergeDownloadRows(
            active = emptyList(),
            unfinished = listOf(db()),
            partialBytes = partials("m/f.gguf" to 40L)
        )

        val row = rows.single()
        assertEquals(DownloadStatus.PAUSED, row.status)
        assertNull(row.workId)
        assertEquals(0.4f, row.progress)
        assertEquals(40L, row.downloadedBytes)
        assertEquals(100L, row.totalBytes)
        assertEquals(0L, row.bytesPerSecond)
    }

    @Test
    fun `a failed file keeps its error so the row can explain itself`() {
        val rows = mergeDownloadRows(
            active = emptyList(),
            unfinished = listOf(db(status = FileDownloadStatus.FAILED, error = "HTTP 401")),
            partialBytes = partials()
        )

        assertEquals(DownloadStatus.FAILED, rows.single().status)
        assertEquals("HTTP 401", rows.single().error)
    }

    @Test
    fun `a live job wins over the stale paused row for the same file`() {
        val rows = mergeDownloadRows(
            active = listOf(live(progress = 0.7f)),
            unfinished = listOf(db()),
            partialBytes = partials("m/f.gguf" to 40L)
        )

        val row = rows.single()
        assertEquals(DownloadStatus.DOWNLOADING, row.status)
        assertEquals(0.7f, row.progress)
        assertEquals(workId, row.workId)
    }

    @Test
    fun `a paused row with no size yet reports zero progress instead of dividing by zero`() {
        val rows = mergeDownloadRows(
            active = emptyList(),
            unfinished = listOf(db(sizeBytes = 0L)),
            partialBytes = partials("m/f.gguf" to 40L)
        )

        assertEquals(0f, rows.single().progress)
    }

    @Test
    fun `progress never exceeds one even when the partial file outgrew the reported size`() {
        val rows = mergeDownloadRows(
            active = emptyList(),
            unfinished = listOf(db(sizeBytes = 100L)),
            partialBytes = partials("m/f.gguf" to 250L)
        )

        assertEquals(1f, rows.single().progress)
    }

    @Test
    fun `running rows come before paused ones and paused before failed`() {
        val rows = mergeDownloadRows(
            active = listOf(live(modelId = "a")),
            unfinished = listOf(
                db(modelId = "c", status = FileDownloadStatus.FAILED),
                db(modelId = "b", status = FileDownloadStatus.PAUSED)
            ),
            partialBytes = partials()
        )

        assertEquals(listOf("a", "b", "c"), rows.map { it.modelId })
    }

    @Test
    fun `a downloaded file is not offered as an unfinished download`() {
        val rows = mergeDownloadRows(
            active = emptyList(),
            unfinished = listOf(db(status = FileDownloadStatus.DOWNLOADED)),
            partialBytes = partials()
        )

        assertEquals(emptyList<ActiveDownload>(), rows)
    }
}
