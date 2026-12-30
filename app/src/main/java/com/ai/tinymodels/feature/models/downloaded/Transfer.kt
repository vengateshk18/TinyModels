package com.ai.tinymodels.feature.models.downloaded

import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.addons.AddOnWait
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.data.imagegen.ImageModelTransferIssue
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.domain.usecase.model.DownloadStatus

internal enum class TransferPhase { PREPARING, WAITING, RUNNING, CHECKING, PAUSED, FAILED }

/** Why a download waits or failed. */
internal enum class TransferReason { TURN, INTERNET, WIFI, CONNECTION, SPACE, DAMAGED, MEMORY }

/** Who has to be asked to pause, continue or drop it. */
internal sealed interface TransferSource {
    data class Text(val download: ActiveDownload) : TransferSource
    /** [licenseId] is the licence that was accepted when the download was first started. */
    data class Picture(val manifest: ImageModelManifest, val licenseId: String?) : TransferSource
    data class Helper(val which: Essential) : TransferSource
}

/** One unfinished download, the same for all kinds of models. */
internal data class Transfer(
    val key: String,
    val kind: LibraryKind,
    val name: String,
    val source: TransferSource,
    val phase: TransferPhase,
    val bytes: Long,
    val total: Long,
    val bytesPerSecond: Long = 0,
    val reason: TransferReason? = null,
    /** The downloader's own explanation. */
    val error: String? = null,
) {
    /** Null while the size is not known. */
    val percent: Int? get() = if (total > 0) (bytes.coerceIn(0, total) * 100 / total).toInt() else null
    val canPause get() = phase == TransferPhase.RUNNING || phase == TransferPhase.WAITING || phase == TransferPhase.PREPARING
    val canContinue get() = phase == TransferPhase.PAUSED || phase == TransferPhase.FAILED
}

internal fun ActiveDownload.asTransfer(): Transfer {
    val file = fileName ?: modelId.substringAfterLast('/')
    return Transfer(
        key = "text:$modelId/$file", kind = LibraryKind.TEXT,
        name = friendlyModelName(DownloadedModelFile(modelId, file, FileDownloadStatus.DOWNLOADING, totalBytes, null, null)),
        source = TransferSource.Text(this),
        phase = when (status) {
            DownloadStatus.IDLE, DownloadStatus.CHECKING_SIZE -> TransferPhase.PREPARING
            DownloadStatus.WAITING_FOR_NETWORK -> TransferPhase.WAITING
            DownloadStatus.DOWNLOADING, DownloadStatus.COMPLETED -> TransferPhase.RUNNING
            DownloadStatus.PAUSED -> TransferPhase.PAUSED
            DownloadStatus.FAILED -> TransferPhase.FAILED
        },
        bytes = downloadedBytes, total = totalBytes, bytesPerSecond = bytesPerSecond,
        reason = if (status == DownloadStatus.WAITING_FOR_NETWORK) TransferReason.INTERNET else null,
        error = error?.takeIf { status == DownloadStatus.FAILED && it.isNotBlank() }
    )
}

/** Null when there is nothing unfinished. */
internal fun ImageModelDownloadStatus.asTransfer(manifest: ImageModelManifest, name: String, licenseId: String?): Transfer? {
    val phase = when (phase) {
        ImageModelDownloadPhase.IDLE, ImageModelDownloadPhase.COMPLETE -> return null
        ImageModelDownloadPhase.QUEUED -> TransferPhase.WAITING
        ImageModelDownloadPhase.DOWNLOADING -> TransferPhase.RUNNING
        ImageModelDownloadPhase.VERIFYING -> TransferPhase.CHECKING
        ImageModelDownloadPhase.PAUSED -> TransferPhase.PAUSED
        ImageModelDownloadPhase.FAILED -> TransferPhase.FAILED
    }
    return Transfer(
        "image:${manifest.id}", LibraryKind.IMAGE, name, TransferSource.Picture(manifest, licenseId), phase,
        downloadedBytes, totalBytes, bytesPerSecond,
        reason = when {
            phase == TransferPhase.WAITING -> TransferReason.TURN
            phase != TransferPhase.FAILED -> null
            issue == ImageModelTransferIssue.LOW_STORAGE -> TransferReason.SPACE
            issue == ImageModelTransferIssue.INVALID_FILE -> TransferReason.DAMAGED
            issue == ImageModelTransferIssue.LOW_RAM -> TransferReason.MEMORY
            else -> TransferReason.CONNECTION
        }
    )
}

internal val EssentialModel.transferKey get() = "essential:$which"

/** Null when it is here, or nobody asked for it. The name is filled in by the screen, which knows the language. */
internal fun EssentialModel.asTransfer(): Transfer? {
    fun transfer(phase: TransferPhase, bytes: Long, total: Long, reason: TransferReason? = null) = Transfer(
        transferKey, LibraryKind.ESSENTIAL, "", TransferSource.Helper(which), phase, bytes, total.takeIf { it > 0 } ?: which.bytes, reason = reason
    )
    return when (val now = state) {
        AddOnState.Ready, AddOnState.Missing -> null
        is AddOnState.Paused -> transfer(TransferPhase.PAUSED, now.bytes, now.total)
        is AddOnState.Failed -> transfer(TransferPhase.FAILED, 0, 0, if (now.noSpace) TransferReason.SPACE else TransferReason.CONNECTION)
        is AddOnState.Downloading -> when (now.waiting) {
            null -> transfer(TransferPhase.RUNNING, now.bytes, now.total)
            AddOnWait.CONNECTION -> transfer(TransferPhase.WAITING, now.bytes, now.total, TransferReason.INTERNET)
            AddOnWait.WIFI -> transfer(TransferPhase.WAITING, now.bytes, now.total, TransferReason.WIFI)
            AddOnWait.QUEUED -> transfer(TransferPhase.WAITING, now.bytes, now.total, TransferReason.TURN)
        }
    }
}
