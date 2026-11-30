package com.ai.tinymodels.domain.usecase.model

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus

/**
 * Builds the one downloads list the UI renders, from the two places a download
 * can live: WorkManager (running right now) and Room (stopped, but resumable).
 *
 * A live job always wins for its file — the DB status lags behind a resume by a
 * moment, and showing "Paused" while bytes are arriving would be a lie.
 *
 * [partialBytes] supplies the size of the `.part` file on disk for a stopped
 * download, so a paused row can still show how much of the file is already
 * there. It is a parameter (not a file read) to keep this pure and testable.
 */
fun mergeDownloadRows(
    active: List<ActiveDownload>,
    unfinished: List<DownloadedModelFile>,
    partialBytes: (modelId: String, fileName: String) -> Long
): List<ActiveDownload> {
    val liveFiles = active.mapNotNull { row -> row.fileName?.let { "${row.modelId}/$it" } }.toSet()

    val restored = unfinished.mapNotNull { file ->
        val status = when (file.status) {
            FileDownloadStatus.PAUSED -> DownloadStatus.PAUSED
            FileDownloadStatus.FAILED -> DownloadStatus.FAILED
            else -> return@mapNotNull null
        }
        if ("${file.modelId}/${file.fileName}" in liveFiles) return@mapNotNull null

        val partial = partialBytes(file.modelId, file.fileName).coerceAtLeast(0L)
        val progress = if (file.sizeBytes > 0L) {
            (partial.toFloat() / file.sizeBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        ActiveDownload(
            workId = null,
            modelId = file.modelId,
            fileName = file.fileName,
            status = status,
            progress = progress,
            downloadedBytes = partial,
            totalBytes = file.sizeBytes,
            bytesPerSecond = 0L,
            error = file.error
        )
    }

    return (active + restored).sortedWith(
        compareBy(
            { phaseRank(it.status) },
            { it.modelId },
            { it.fileName.orEmpty() }
        )
    )
}

/** Running first, then queued, paused, failed — the order a user acts on. */
private fun phaseRank(status: DownloadStatus): Int = when (status) {
    DownloadStatus.DOWNLOADING -> 0
    DownloadStatus.CHECKING_SIZE -> 1
    DownloadStatus.WAITING_FOR_NETWORK -> 2
    DownloadStatus.PAUSED -> 3
    DownloadStatus.FAILED -> 4
    DownloadStatus.IDLE, DownloadStatus.COMPLETED -> 5
}

/**
 * Shapes a single [DownloadState] (Home's recommended model) for the shared
 * download row composables, so its progress/ETA/actions match the rest of the app.
 */
fun DownloadState.asActiveDownload(modelId: String, fileName: String?): ActiveDownload =
    ActiveDownload(
        workId = null,
        modelId = modelId,
        fileName = fileName,
        status = status,
        progress = progress,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        bytesPerSecond = bytesPerSecond,
        error = error
    )
