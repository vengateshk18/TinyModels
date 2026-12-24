package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelFile
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.domain.model.DeviceFitLevel
import com.ai.tinymodels.domain.usecase.model.FileRowPhase
import com.ai.tinymodels.domain.usecase.model.FileRowState

/** The exact pinned URL for a reviewed catalog file, for sharing or a browser fallback. */
internal fun studioDirectModelLink(modelId: String, file: ImageModelFile): String? =
    file.takeIf { it in ImageModelCatalog.find(modelId)?.files.orEmpty() }?.downloadUrl

internal data class StudioModelFileState(val row: FileRowState, val verifying: Boolean = false)

internal fun studioModelFileState(
    transfer: ImageModelDownloadStatus?,
    installed: Boolean,
    fileBytes: Long,
    offset: Long = 0,
): StudioModelFileState {
    if (installed) return StudioModelFileState(FileRowState(FileRowPhase.DOWNLOADED, 1f, fileBytes, fileBytes))
    val verifying = transfer?.phase == ImageModelDownloadPhase.VERIFYING ||
        transfer?.phase == ImageModelDownloadPhase.COMPLETE
    val phase = when (transfer?.phase) {
        ImageModelDownloadPhase.QUEUED -> FileRowPhase.QUEUED
        ImageModelDownloadPhase.DOWNLOADING, ImageModelDownloadPhase.VERIFYING, ImageModelDownloadPhase.COMPLETE ->
            FileRowPhase.DOWNLOADING
        ImageModelDownloadPhase.PAUSED -> FileRowPhase.PAUSED
        ImageModelDownloadPhase.FAILED -> FileRowPhase.FAILED
        null, ImageModelDownloadPhase.IDLE -> FileRowPhase.IDLE
    }
    val aggregateBytes = transfer?.downloadedBytes ?: 0L
    val downloaded = (aggregateBytes - offset).coerceIn(0L, fileBytes)
    val bytes = StudioTransferBytes(downloaded, fileBytes)
    val speed = if (!verifying && phase == FileRowPhase.DOWNLOADING &&
        aggregateBytes >= offset && downloaded < fileBytes
    ) transfer?.bytesPerSecond?.coerceAtLeast(0L) ?: 0L else 0L
    return StudioModelFileState(FileRowState(phase, bytes.fraction ?: 0f, bytes.downloaded, bytes.total, speed), verifying)
}

internal fun studioFileFit(fit: ImageModelFit?): DeviceFitLevel = when (fit) {
    null, ImageModelFit.BACKEND_UNAVAILABLE -> DeviceFitLevel.UNKNOWN
    ImageModelFit.INSUFFICIENT_RAM, ImageModelFit.INSUFFICIENT_STORAGE -> DeviceFitLevel.TOO_LARGE
    ImageModelFit.LOW_HEADROOM, ImageModelFit.TOO_HOT -> DeviceFitLevel.BORDERLINE
    ImageModelFit.READY -> DeviceFitLevel.GOOD
}

internal enum class StudioDownloadTap { NONE, CONFIRM, START }

internal fun studioDownloadTap(
    phase: ImageModelDownloadPhase?,
    allowed: Boolean,
    termsAccepted: Boolean,
): StudioDownloadTap = when {
    !allowed -> StudioDownloadTap.NONE
    phase == ImageModelDownloadPhase.IDLE || phase == ImageModelDownloadPhase.PAUSED ||
        phase == ImageModelDownloadPhase.FAILED -> if (termsAccepted) StudioDownloadTap.START else StudioDownloadTap.CONFIRM
    else -> StudioDownloadTap.NONE
}

// The import-only placeholder reports zero progress/cost; it cannot authorize a smaller import copy.
internal fun studioTransferBudget(status: ImageModelDownloadStatus?, managedDownload: Boolean): Long? =
    status?.requiredFreeBytes?.takeIf { managedDownload }
