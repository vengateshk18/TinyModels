package com.ai.tinymodels.feature.server

import androidx.compose.foundation.background
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ai.tinymodels.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ServerAddress(state: ServerState.Running) {
    val colors = LocalServerDetailColors.current
    val context = LocalContext.current
    val baseUrlLabel = stringResource(R.string.server_base_url)
    var copyCount by remember(state.baseUrl) { mutableStateOf(0) }
    var copied by remember(state.baseUrl) { mutableStateOf(false) }
    LaunchedEffect(state.baseUrl, copyCount) {
        if (copyCount > 0) {
            delay(1800)
            copied = false
        }
    }
    ServerSection(stringResource(R.string.server_motion_connection)) {
        ServerDetailCard {
            ServerCardLabel(baseUrlLabel)
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(state.baseUrl, Modifier.weight(1f).padding(vertical = 10.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                IconButton(
                    onClick = {
                        copyToClipboard(context, baseUrlLabel, state.baseUrl, secret = false)
                        copied = true
                        copyCount++
                    },
                    modifier = Modifier.testTag("server-copy-url").semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Icon(if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy, stringResource(if (copied) R.string.server_copied else R.string.server_motion_copy_url), tint = colors.accent)
                }
            }
            TestConnection(state)
        }
    }
}

@Composable
private fun TestConnection(state: ServerState.Running) {
    var testing by remember(state.baseUrl, state.apiKey) { mutableStateOf(false) }
    var success by remember(state.baseUrl, state.apiKey) { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    val colors = LocalServerDetailColors.current
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("server-test"),
        enabled = !testing, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, if (testing) colors.line else colors.accent),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.accent),
        onClick = {
            testing = true
            success = null
            scope.launch {
                try {
                    success = AppServerController.testConnection()
                } finally {
                    testing = false
                }
            }
        }
    ) {
        ServerButtonLabel(Icons.Filled.Wifi, stringResource(if (testing) R.string.server_testing else R.string.server_test_connection))
    }
    Crossfade(success, animationSpec = tween(140), label = "connection result") { result ->
        val ok = result ?: return@Crossfade
        Text(
            stringResource(if (ok) R.string.server_test_ok else R.string.server_test_failed),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = if (ok) LocalServerDetailColors.current.liveIcon else LocalServerDetailColors.current.error
        )
    }
}

@Composable
internal fun ClientSetup(
    state: ServerState.Running,
    openRequest: Boolean = false,
    onOpened: () -> Unit = {},
) {
    val colors = LocalServerDetailColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val header = remember { BringIntoViewRequester() }
    LaunchedEffect(openRequest) {
        if (openRequest) {
            expanded = true
            withFrameNanos { }
            header.bringIntoView()
            onOpened()
        }
    }
    val degrees by animateFloatAsState(if (expanded) 180f else 0f, label = "expand")
    val expandedLabel = stringResource(if (expanded) R.string.server_motion_expanded else R.string.server_motion_collapsed)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.card, contentColor = colors.ink, shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.line),
    ) {
        Column {
            Surface(
                onClick = { expanded = !expanded },
                color = colors.card,
                contentColor = colors.accent,
                modifier = Modifier.fillMaxWidth()
                    .testTag("server-setup").bringIntoViewRequester(header)
                    .semantics { stateDescription = expandedLabel },
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconTile(Icons.Filled.Key)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.server_client_setup), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                        Text(stringResource(R.string.server_client_subtitle), style = MaterialTheme.typography.bodySmall, color = colors.soft)
                    }
                    Icon(Icons.Filled.ExpandMore, null, Modifier.rotate(degrees))
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(180)) + fadeIn(tween(140)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(120)),
            ) {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.server_client_hint),
                        style = MaterialTheme.typography.bodyMedium, color = colors.soft)
                    if (state.modelId.isNotBlank()) CopyField(stringResource(R.string.downloaded_file_model_id), state.modelId)
                    CopyField(stringResource(R.string.server_api_key), state.apiKey, secret = true)
                    RotateKey(state)
                    HorizontalDivider(color = colors.line)
                    SectionTitle(R.string.server_endpoints)
                    SERVER_ENDPOINTS.forEach { (method, path) -> EndpointRow(method, path) }
                    Text(stringResource(R.string.server_streaming),
                        style = MaterialTheme.typography.bodyMedium, color = colors.soft)
                }
            }
        }
    }
}

@Composable
private fun RotateKey(state: ServerState.Running) {
    var confirm by remember(state.baseUrl, state.apiKey) { mutableStateOf(false) }
    TextButton(onClick = { confirm = true },
        colors = ButtonDefaults.textButtonColors(contentColor = LocalServerDetailColors.current.accent)) {
        ServerButtonLabel(Icons.Filled.Refresh, stringResource(R.string.server_rotate))
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.server_rotate_prompt)) },
            text = { Text(stringResource(R.string.server_rotate_explanation)) },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { ServerButtonLabel(Icons.Filled.Close, stringResource(R.string.common_cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    AppServerController.rotateKey()
                }) { ServerButtonLabel(Icons.Filled.Refresh, stringResource(R.string.server_rotate)) }
            }
        )
    }
}

@Composable
private fun CopyField(label: String, value: String, secret: Boolean = false) {
    val context = LocalContext.current
    var reveal by remember(value) { mutableStateOf(false) }
    if (secret) LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { reveal = false }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (secret) "••••••••" else value, Modifier.weight(1f),
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium
            )
            if (secret) {
                IconButton(onClick = { reveal = true }, modifier = Modifier.testTag("server-reveal-key")) {
                    Icon(Icons.Filled.Visibility, stringResource(R.string.server_show_key))
                }
            }
            IconButton(onClick = { copyToClipboard(context, label, value, secret) }) {
                Icon(Icons.Filled.ContentCopy, stringResource(R.string.server_copy, label))
            }
        }
    }
    if (secret && reveal) {
        AlertDialog(
            onDismissRequest = { reveal = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(label) },
            text = { Text(value, Modifier.semantics { isSensitiveData = true }, fontFamily = FontFamily.Monospace) },
            dismissButton = {
                TextButton(onClick = { reveal = false }) { ServerButtonLabel(Icons.Filled.Close, stringResource(R.string.common_close)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    copyToClipboard(context, label, value, true)
                    reveal = false
                }) { ServerButtonLabel(Icons.Filled.ContentCopy, stringResource(R.string.benchmark_copy)) }
            }
        )
    }
}

private fun copyToClipboard(context: Context, label: String, value: String, secret: Boolean) {
    val clip = ClipData.newPlainText(label, value)
    if (secret) {
        // Use the literal for Android versions before API 33.
        clip.description.extras = PersistableBundle().apply {
            val sensitive = if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE
                else "android.content.extra.IS_SENSITIVE"
            putBoolean(sensitive, true)
        }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) {
        Toast.makeText(context, R.string.server_copied, Toast.LENGTH_SHORT).show()
    }
}

/** Everything the server answers, in the order people usually need it. */
internal val SERVER_ENDPOINTS = listOf(
    "GET" to "/v1/models", "POST" to "/v1/chat/completions", "POST" to "/v1/images/generations", "POST" to "/v1/audio/speech", "POST" to "/v1/embeddings"
)

@Composable
private fun EndpointRow(method: String, path: String) {
    val colors = LocalServerDetailColors.current
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(start = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            method, Modifier.background(colors.selected.container, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
            color = colors.selected.content, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
        )
        Text(path, Modifier.weight(1f), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        IconButton({ copyToClipboard(context, path, path, secret = false) }) { Icon(Icons.Filled.ContentCopy, stringResource(R.string.server_copy, path), Modifier.size(20.dp)) }
    }
}
