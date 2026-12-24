package com.ai.tinymodels.data.imagegen

enum class ImageModelDownloadPhase { IDLE, QUEUED, DOWNLOADING, VERIFYING, PAUSED, COMPLETE, FAILED }

data class ImageModelDownloadStatus(
    val phase: ImageModelDownloadPhase,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val requiredFreeBytes: Long,
    val issue: ImageModelTransferIssue? = null,
    val bytesPerSecond: Long = 0L,
)

internal enum class DownloadWorkStage { QUEUED, RUNNING, CANCELLED, SUCCEEDED, FAILED }

internal data class DownloadWorkSnapshot(
    val stage: DownloadWorkStage,
    val verifying: Boolean = false,
    val issue: ImageModelTransferIssue? = null,
    val bytesPerSecond: Long = 0L,
)

internal fun presentImageDownload(
    work: DownloadWorkSnapshot?,
    partialBytes: Long,
    totalBytes: Long,
    storageMargin: Long,
    installed: Boolean,
): ImageModelDownloadStatus {
    val bytes = partialBytes.coerceIn(0L, totalBytes)
    val phase = when {
        installed -> ImageModelDownloadPhase.COMPLETE
        work?.stage == DownloadWorkStage.QUEUED -> ImageModelDownloadPhase.QUEUED
        work?.stage == DownloadWorkStage.RUNNING -> if (work.verifying) ImageModelDownloadPhase.VERIFYING
            else ImageModelDownloadPhase.DOWNLOADING
        work?.stage == DownloadWorkStage.FAILED || work?.stage == DownloadWorkStage.SUCCEEDED -> ImageModelDownloadPhase.FAILED
        bytes > 0L -> ImageModelDownloadPhase.PAUSED
        else -> ImageModelDownloadPhase.IDLE
    }
    return ImageModelDownloadStatus(
        phase = phase,
        downloadedBytes = if (installed) totalBytes else bytes,
        totalBytes = totalBytes,
        requiredFreeBytes = if (installed) 0L else totalBytes - bytes + storageMargin,
        issue = if (phase == ImageModelDownloadPhase.FAILED) work?.issue ?: ImageModelTransferIssue.IO else null,
        bytesPerSecond = if (phase == ImageModelDownloadPhase.DOWNLOADING) {
            work?.bytesPerSecond?.coerceAtLeast(0L) ?: 0L
        } else 0L,
    )
}

/** Absolute file length includes a retained prefix; measure only the bytes transferred this window. */
internal class ImageModelTransferRate {
    private var lastBytes = 0L
    private var baselineBytes = 0L
    private var baselineMs: Long? = null

    fun observe(bytes: Long, monotonicMs: Long) {
        if (baselineMs == null || bytes < lastBytes) {
            // First sample or a new full response after the server ignored Range.
            baselineBytes = bytes
            baselineMs = monotonicMs
        }
        lastBytes = bytes
    }

    fun bytesPerSecond(monotonicMs: Long): Long {
        val startedAt = baselineMs ?: return 0L
        val elapsedMs = monotonicMs - startedAt
        val deltaBytes = lastBytes - baselineBytes
        baselineMs = monotonicMs
        baselineBytes = lastBytes
        if (elapsedMs < 500L || deltaBytes <= 0L) return 0L
        return deltaBytes * 1000L / elapsedMs
    }
}
