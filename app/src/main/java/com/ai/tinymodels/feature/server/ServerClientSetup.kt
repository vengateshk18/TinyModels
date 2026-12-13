package com.ai.tinymodels.feature.server

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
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

@Composable
internal fun ServerAddress(state: ServerState.Running) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CopyField(stringResource(R.string.server_base_url), state.baseUrl)
            state.expiresAtElapsedMs?.let { expires -> RemainingTime(expires) }
            TestConnection(state)
        }
    }
}

@Composable
private fun TestConnection(state: ServerState.Running) {
    var testing by remember(state) { mutableStateOf(false) }
    var success by remember(state) { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    TextButton(
        enabled = !testing,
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
        Text(stringResource(if (testing) R.string.server_testing else R.string.server_test_connection))
    }
    success?.let { ok ->
        Text(
            stringResource(if (ok) R.string.server_test_ok else R.string.server_test_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun RemainingTime(expires: Long) {
    fun remaining() = expires - SystemClock.elapsedRealtime()
    var time by remember(expires) { mutableStateOf(serverCountdown(remaining())) }
    LaunchedEffect(expires) {
        while (remaining() > 0L) {
            time = serverCountdown(remaining())
            delay(1000)
        }
        time = serverCountdown(0L)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(Icons.Filled.Timer, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            stringResource(R.string.server_remaining, time),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
internal fun ClientSetup(state: ServerState.Running) {
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    val degrees by animateFloatAsState(if (expanded) 180f else 0f, label = "expand")
    Surface(
        color = colors.surfaceContainer, shape = RoundedCornerShape(20.dp)
    ) {
        Column {
            Surface(
                onClick = { expanded = !expanded },
                color = colors.surfaceContainer,
                modifier = Modifier.testTag("server-setup")
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Key, null, tint = colors.primary)
                    Text(
                        stringResource(R.string.server_client_setup), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Icon(Icons.Filled.ExpandMore, null, Modifier.rotate(degrees))
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        stringResource(R.string.server_client_hint),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
                    )
                    CopyField(stringResource(R.string.downloaded_file_model_id), state.modelId)
                    CopyField(stringResource(R.string.server_api_key), state.apiKey, secret = true)
                    RotateKey(state)
                    HorizontalDivider()
                    SectionTitle(R.string.server_endpoints)
                    Text(
                        "GET /v1/models\nGET /v1/models/{id}\nPOST /v1/chat/completions",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        stringResource(R.string.server_streaming),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RotateKey(state: ServerState.Running) {
    var confirm by remember(state) { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }) {
        Text(stringResource(R.string.server_rotate))
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.server_rotate_prompt)) },
            text = { Text(stringResource(R.string.server_rotate_explanation)) },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    AppServerController.rotateKey()
                }) { Text(stringResource(R.string.server_rotate)) }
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
                TextButton(onClick = { reveal = false }) { Text(stringResource(R.string.common_close)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    copyToClipboard(context, label, value, true)
                    reveal = false
                }) { Text(stringResource(R.string.benchmark_copy)) }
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
