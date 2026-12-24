package com.ai.tinymodels.feature.models.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.models.LegacyImageDownload
import com.ai.tinymodels.feature.models.LegacyImageDownloadsViewModel

/** Unlike regular downloaded chat items, these can only be recovered into Studio or removed. */
@Composable
internal fun LegacyImageDownloads(
    files: List<LegacyImageDownload>,
    viewModel: LegacyImageDownloadsViewModel,
    modifier: Modifier = Modifier,
) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    var pendingRemoval by remember { mutableStateOf<LegacyImageDownload?>(null) }
    if (files.isNotEmpty()) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.model_kind_legacy_title), style = MaterialTheme.typography.titleMedium)
            files.forEach { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.row.fileName.substringAfterLast('/'), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.model_kind_legacy_image), style = MaterialTheme.typography.labelMedium)
                        if (item.catalogId != null && BuildConfig.IMAGE_STUDIO_PREVIEW) {
                            Button(
                                enabled = !busy,
                                onClick = { viewModel.move(item) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.model_kind_legacy_move)) }
                        }
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { pendingRemoval = item },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(R.string.model_kind_legacy_remove)) }
                    }
                }
            }
        }
    }
    pendingRemoval?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(stringResource(R.string.model_kind_legacy_remove_title)) },
            text = { Text(stringResource(R.string.model_kind_legacy_remove_body)) },
            confirmButton = {
                TextButton(onClick = { pendingRemoval = null; viewModel.remove(item) }) {
                    Text(stringResource(R.string.model_kind_legacy_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
    if (failed) {
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            text = { Text(stringResource(R.string.model_kind_legacy_failed)) },
            confirmButton = {
                TextButton(onClick = viewModel::clearError) { Text(stringResource(R.string.common_ok)) }
            },
        )
    }
}
