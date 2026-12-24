package com.ai.tinymodels.feature.home

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.server.AppServerController
import com.ai.tinymodels.feature.server.ServerState
import com.ai.tinymodels.feature.server.serverCountdown
import kotlinx.coroutines.delay

@Composable
internal fun HomeServerCapsule(onClick: () -> Unit) {
    val state by AppServerController.state.collectAsStateWithLifecycle()
    val deadline = (state as? ServerState.Running)?.expiresAtElapsedMs
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(SystemClock.elapsedRealtime(), deadline, lifecycle) {
        if (deadline == null) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = SystemClock.elapsedRealtime()
                val remaining = deadline - value
                if (remaining <= 0L) break
                delay((remaining % 1_000L).takeIf { it > 0 } ?: 1_000L)
            }
        }
    }
    val remainingMs = deadline?.minus(now)
    val expired = remainingMs != null && remainingMs <= 0L
    val live = state is ServerState.Running && !expired
    val time = remainingMs?.takeIf { it > 0L }?.let(::serverCountdown)
    val colorScheme = MaterialTheme.colorScheme
    val failed = state is ServerState.Failed
    val fill by animateColorAsState(
        when {
            live -> colorScheme.secondaryContainer
            failed -> colorScheme.errorContainer
            else -> colorScheme.surfaceContainerHighest
        },
        label = "Server capsule"
    )
    val textColor = when {
        live -> colorScheme.onSecondaryContainer
        failed -> colorScheme.onErrorContainer
        else -> colorScheme.onSurfaceVariant
    }
    val status = stringResource(if (expired) R.string.server_stopping else when (state) {
        ServerState.Idle -> R.string.server_stopped
        ServerState.Starting -> R.string.server_loading
        ServerState.Connecting -> R.string.server_connecting
        ServerState.Stopping -> R.string.server_stopping
        is ServerState.Running -> R.string.server_active
        is ServerState.Failed -> R.string.server_failed
    })
    val title = stringResource(R.string.server_title)
    val remaining = time.takeIf { live }?.let { stringResource(R.string.server_remaining, it) }
    val description = listOfNotNull(title, status, remaining).joinToString(", ")
    Surface(
        onClick = onClick,
        modifier = Modifier.widthIn(max = 168.dp).semantics { contentDescription = description },
        shape = CircleShape,
        color = fill,
        contentColor = textColor,
        border = if (live) null else BorderStroke(1.dp, colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (live) Box(Modifier.size(7.dp).background(textColor, CircleShape))
            else Icon(Icons.Filled.Dns, null, Modifier.size(14.dp), tint = textColor)
            Text(status, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium)
            time.takeIf { live }?.let {
                Text(it, color = textColor, fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}
