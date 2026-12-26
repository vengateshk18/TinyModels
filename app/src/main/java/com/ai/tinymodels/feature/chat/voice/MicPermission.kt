package com.ai.tinymodels.feature.chat.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood

internal fun Context.hasMicPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

internal enum class MicPermissionAction { START, REQUEST, EXPLAIN, SETTINGS }

/** [refused] only when the answer has just come back. When Android no longer asks, that answer is an immediate no, and only Settings can help. */
internal fun micPermissionAction(granted: Boolean, refused: Boolean, rationale: Boolean) = when {
    granted -> MicPermissionAction.START
    rationale -> MicPermissionAction.EXPLAIN
    !refused -> MicPermissionAction.REQUEST
    else -> MicPermissionAction.SETTINGS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberMicPermission(onGranted: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val grantedCallback by rememberUpdatedState(onGranted)
    var recovery by rememberSaveable { mutableStateOf<MicPermissionAction?>(null) }
    var requesting by rememberSaveable { mutableStateOf(false) }
    fun rationale() = context.activity()?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        requesting = false
        if (granted) {
            recovery = null
            grantedCallback()
        } else {
            recovery = micPermissionAction(granted = false, refused = true, rationale())
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (context.hasMicPermission()) recovery = null
    }
    fun request() {
        if (requesting) return
        requesting = true
        permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    recovery?.let { action ->
        ModalBottomSheet(onDismissRequest = { recovery = null }) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Tiny(TinyMood.LISTENING, Modifier.size(96.dp))
                Text(stringResource(R.string.voice_mic_access), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(if (action == MicPermissionAction.SETTINGS) R.string.voice_mic_settings_body
                    else R.string.voice_mic_rationale))
                Button(onClick = {
                    recovery = null
                    if (action == MicPermissionAction.SETTINGS) {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    } else request()
                }) {
                    Text(stringResource(if (action == MicPermissionAction.SETTINGS) R.string.voice_mic_settings else R.string.voice_mic_allow))
                }
                TextButton(onClick = { recovery = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    }

    return {
        if (!requesting) when (val action = micPermissionAction(context.hasMicPermission(), refused = false, rationale())) {
            MicPermissionAction.START -> grantedCallback()
            MicPermissionAction.REQUEST -> request()
            else -> recovery = action
        }
    }
}
