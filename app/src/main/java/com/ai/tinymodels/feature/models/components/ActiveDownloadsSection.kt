package com.ai.tinymodels.feature.models.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.withTabularFigures
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.domain.usecase.model.DownloadStatus

/**
 * The downloads section: every live WorkManager job *and* every stopped,
 * resumable file, each with the same controls the model-detail file rows use —
 * progress, bytes, speed, ETA, Pause, Resume, Retry and Cancel.
 *
 * Shared by the Downloaded-models screen, the Models tab and Home so all three
 * behave identically, and so a pause anywhere is recoverable from any of them.
 */
@Composable
fun ActiveDownloadsSection(
    downloads: List<ActiveDownload>,
    onPause: (ActiveDownload) -> Unit,
    onResume: (ActiveDownload) -> Unit,
    onCancel: (ActiveDownload) -> Unit,
    modifier: Modifier = Modifier
) {
    if (downloads.isEmpty()) return

    // Cancelling throws away partial bytes, so it is the one destructive action
    // here: confirm it once, in one place, instead of per screen.
    var pendingCancel by remember { mutableStateOf<ActiveDownload?>(null) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.downloads_section_title, downloads.size),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        downloads.forEach { download ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    DownloadHeader(download)
                    Spacer(modifier = Modifier.height(10.dp))
                    DownloadProgressLine(download)
                    Spacer(modifier = Modifier.height(12.dp))
                    DownloadActions(
                        download = download,
                        onPause = { onPause(download) },
                        onResume = { onResume(download) },
                        onCancelRequest = { pendingCancel = download }
                    )
                }
            }
        }
    }

    pendingCancel?.let { target ->
        DownloadCancelDialog(
            onDismiss = { pendingCancel = null },
            onConfirm = {
                pendingCancel = null
                onCancel(target)
            }
        )
    }
}

/** File name + model id, with an icon that matches the phase. */
@Composable
private fun DownloadHeader(download: ActiveDownload) {
    val failed = download.status == DownloadStatus.FAILED
    val paused = download.status == DownloadStatus.PAUSED
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = when {
                failed -> Icons.Filled.Refresh
                paused -> Icons.Filled.Pause
                else -> Icons.Filled.Downloading
            },
            contentDescription = null,
            tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                download.fileName?.substringAfterLast("/")
                    ?: download.modelId.substringAfterLast("/"),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                download.modelId,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Progress bar + the one-line status (bytes, percentage, speed, ETA — or the
 * reason a download failed). Reused by Home's recommended-model card so the
 * numbers read the same everywhere.
 */
@Composable
fun DownloadProgressLine(
    download: ActiveDownload,
    modifier: Modifier = Modifier,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val queued = download.status == DownloadStatus.WAITING_FOR_NETWORK
    val stopped = download.status == DownloadStatus.PAUSED ||
        download.status == DownloadStatus.FAILED
    val failed = download.status == DownloadStatus.FAILED

    Column(modifier = modifier.fillMaxWidth()) {
        if (queued) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                trackColor = trackColor,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            LinearProgressIndicator(
                progress = { download.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                trackColor = trackColor,
                color = if (stopped) contentColor else MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            ActiveDownloadsStatus.line(download, LocalContext.current.resources),
            style = MaterialTheme.typography.bodySmall.withTabularFigures(),
            color = if (failed) MaterialTheme.colorScheme.error else contentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Pause / Resume / Retry + Cancel, mirroring the model-detail file actions.
 * Cancel is routed through [onCancelRequest] so the host can confirm it.
 */
@Composable
fun DownloadActions(
    download: ActiveDownload,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancelRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val running = download.status == DownloadStatus.DOWNLOADING ||
        download.status == DownloadStatus.CHECKING_SIZE ||
        download.status == DownloadStatus.WAITING_FOR_NETWORK
    val stopped = download.status == DownloadStatus.PAUSED ||
        download.status == DownloadStatus.FAILED
    val failed = download.status == DownloadStatus.FAILED

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when {
            running -> {
                OutlinedButton(
                    onClick = onPause,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(
                        Icons.Filled.Pause,
                        contentDescription = stringResource(R.string.downloads_pause_content_description),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.notification_pause))
                }
            }
            stopped -> {
                Button(onClick = onResume, modifier = Modifier.weight(1f)) {
                    Icon(
                        if (failed) Icons.Filled.Refresh else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.downloads_resume_content_description),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (failed) R.string.common_retry else R.string.common_resume
                        )
                    )
                }
            }
        }
        OutlinedButton(
            onClick = onCancelRequest,
            modifier = Modifier.weight(1f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.downloads_cancel_content_description),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.common_cancel))
        }
    }
}

/** "Cancel download?" — the only destructive action in the downloads UI. */
@Composable
fun DownloadCancelDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.downloads_cancel_title)) },
        text = { Text(stringResource(R.string.downloads_cancel_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(R.string.downloads_cancel_confirm),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_cancel_keep))
            }
        }
    )
}
