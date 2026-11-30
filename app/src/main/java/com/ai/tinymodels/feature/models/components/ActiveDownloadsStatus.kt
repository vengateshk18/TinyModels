package com.ai.tinymodels.feature.models.components

import android.content.res.Resources
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.domain.usecase.model.DownloadEta
import com.ai.tinymodels.domain.usecase.model.DownloadStatus

/**
 * The one-line status shown under a download row: `10.00 MB / 100.00 MB(10%) •
 * 1.00 MB/s • 2m 14s left`. Kept outside the composable so the exact format is
 * pinned by unit tests ([ActiveDownloadsStatusTest]).
 *
 * Every phase answers a different question, so each gets its own line: a running
 * download reports transfer + ETA, a paused one reports what is already on disk,
 * a failed one reports why.
 */
internal object ActiveDownloadsStatus {

    fun line(download: ActiveDownload, res: Resources): String {
        when (download.status) {
            DownloadStatus.WAITING_FOR_NETWORK -> return res.getString(R.string.downloads_waiting_for_network)
            DownloadStatus.PAUSED -> return paused(download, res)
            DownloadStatus.FAILED -> return download.error
                ?.takeIf { it.isNotBlank() }
                ?: res.getString(R.string.downloads_failed_line)
            else -> Unit
        }

        val bytes = if (download.totalBytes > 0) {
            res.getString(
                R.string.downloads_progress_bytes,
                Formatters.formatBytes(download.downloadedBytes, res),
                Formatters.formatBytes(download.totalBytes, res)
            )
        } else {
            Formatters.formatBytes(download.downloadedBytes, res)
        }
        val pct = res.getString(
            R.string.downloads_progress_percent,
            (download.progress * 100).toInt().coerceIn(0, 100)
        )
        val speed = if (download.bytesPerSecond > 0) {
            res.getString(
                R.string.downloads_progress_speed,
                Formatters.formatBytes(download.bytesPerSecond, res)
            )
        } else ""
        val eta = DownloadEta
            .label(download.downloadedBytes, download.totalBytes, download.bytesPerSecond)
            ?.let { res.getString(R.string.downloads_progress_eta, it) }
            .orEmpty()
        return "$bytes$pct$speed$eta"
    }

    private fun paused(download: ActiveDownload, res: Resources): String {
        if (download.totalBytes <= 0L) {
            return res.getString(
                R.string.downloads_paused_line,
                Formatters.formatBytes(download.downloadedBytes, res),
                res.getString(R.string.common_unknown)
            )
        }
        return res.getString(
            R.string.downloads_paused_line,
            Formatters.formatBytes(download.downloadedBytes, res),
            Formatters.formatBytes(download.totalBytes, res)
        )
    }
}
