package com.ai.tinymodels.feature.server

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ai.tinymodels.R
import kotlinx.coroutines.delay

/** What is happening, in words and as a picture of Tiny with the server. */
@Composable
internal fun ServerHero(
    scene: ServerScene, model: ServerModel?, running: ServerState.Running?, active: ServerTurnSource?, error: String?, showProgress: Boolean, artHeight: Dp = SCENE_HEIGHT
) {
    val colors = LocalServerDetailColors.current
    val pair = when (scene) {
        ServerScene.LIVE, ServerScene.SWITCHING, ServerScene.CONNECTING -> colors.live
        ServerScene.FAILED, ServerScene.MODEL_FAILED, ServerScene.WIFI_LOST -> colors.failure
        else -> colors.selected
    }
    val fill by animateColorAsState(pair.container, tween(260), label = "Server hero")
    val title = when (scene) {
        ServerScene.EMPTY -> stringResource(R.string.server_motion_empty)
        ServerScene.LOOKING -> stringResource(R.string.server_catalog_loading)
        ServerScene.READY -> stringResource(R.string.server_tagline)
        ServerScene.STARTING -> model?.let { stringResource(R.string.server_loading_named, it.name) } ?: stringResource(R.string.server_loading)
        ServerScene.CONNECTING -> stringResource(R.string.server_motion_connecting)
        ServerScene.LIVE, ServerScene.SWITCHING -> null
        ServerScene.MODEL_FAILED -> stringResource(R.string.server_model_failed)
        ServerScene.WIFI_LOST -> stringResource(R.string.server_wifi_lost)
        ServerScene.FAILED -> stringResource(R.string.server_failed)
        ServerScene.STOPPING -> stringResource(R.string.server_stopping)
        ServerScene.STOPPED -> stringResource(R.string.server_stopped)
        ServerScene.TIME_UP -> stringResource(R.string.server_time_up)
    }
    val hint = when (scene) {
        ServerScene.EMPTY -> stringResource(R.string.server_no_models)
        ServerScene.READY -> stringResource(R.string.server_tagline_hint)
        ServerScene.STARTING -> stringResource(R.string.server_motion_preparing)
        ServerScene.CONNECTING -> stringResource(R.string.server_motion_connecting_hint)
        ServerScene.MODEL_FAILED -> model?.name
        ServerScene.WIFI_LOST -> stringResource(R.string.server_wifi_lost_hint)
        ServerScene.FAILED -> error
        ServerScene.STOPPING -> stringResource(R.string.server_motion_stopping_hint)
        ServerScene.STOPPED -> stringResource(R.string.server_motion_stopped_hint)
        ServerScene.TIME_UP -> stringResource(R.string.server_time_up_hint)
        ServerScene.LOOKING, ServerScene.LIVE, ServerScene.SWITCHING -> null
    }
    val words: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            StatusPill(scene, pair)
            if (running != null) running.access.let { access ->
                Row(Modifier.background(colors.card, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val icon = if (access == ServerAccess.PHONE) Icons.Filled.Smartphone else if (running.wifiLost) Icons.Filled.WifiOff else Icons.Filled.Wifi
                    Icon(icon, null, Modifier.size(16.dp), tint = if (running.wifiLost) colors.error else colors.liveIcon)
                    Text(stringResource(access.label()), color = colors.ink, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (title != null) Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                ServerStateTitle(title) { Text(it, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, letterSpacing = (-.4).sp) }
            }
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium)
            running?.clock?.let { SessionTime(it, compact = title != null) }
            if (showProgress) ServerMotionMeter(title.orEmpty(), Modifier.padding(top = 4.dp).testTag("server-status-progress"))
        }
    }
    Surface(Modifier.fillMaxWidth().testTag("server-status-hero"), shape = RoundedCornerShape(24.dp), color = fill, contentColor = pair.content) {
        // Large text needs the whole width; then Tiny stands above it.
        if (LocalDensity.current.fontScale > 1.3f) Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ServerSceneArt(scene, active, artHeight * .8f)
            words(Modifier.fillMaxWidth())
        } else Row(Modifier.heightIn(min = artHeight + 24.dp).padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            words(Modifier.weight(1f))
            ServerSceneArt(scene, active, artHeight)
        }
    }
}

@Composable
private fun StatusPill(scene: ServerScene, pair: ServerColorPair) {
    val colors = LocalServerDetailColors.current
    val live = scene == ServerScene.LIVE || scene == ServerScene.SWITCHING || scene == ServerScene.MODEL_FAILED
    val text = stringResource(when (scene) {
        ServerScene.READY -> R.string.server_motion_ready
        ServerScene.LIVE, ServerScene.SWITCHING, ServerScene.MODEL_FAILED -> R.string.server_active
        else -> R.string.server_title
    })
    val icon: ImageVector? = when (scene) {
        ServerScene.EMPTY, ServerScene.READY -> Icons.Filled.ViewInAr
        ServerScene.LIVE, ServerScene.SWITCHING, ServerScene.MODEL_FAILED -> Icons.Filled.FiberManualRecord
        ServerScene.WIFI_LOST -> Icons.Filled.WifiOff
        ServerScene.FAILED -> Icons.Filled.ErrorOutline
        ServerScene.STOPPED -> Icons.Filled.Stop
        ServerScene.TIME_UP -> Icons.Filled.Timer
        ServerScene.LOOKING, ServerScene.STARTING, ServerScene.CONNECTING, ServerScene.STOPPING -> null
    }
    val tint = when { live -> colors.liveIcon; scene == ServerScene.FAILED || scene == ServerScene.WIFI_LOST -> colors.error; else -> colors.accent }
    Row(Modifier.background(colors.card, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(15.dp), tint = tint)
        // The progress line below already tells a screen reader that something is going on.
        else CircularProgressIndicator(Modifier.size(13.dp).clearAndSetSemantics {}, color = tint, strokeWidth = 2.dp)
        Text(text, color = colors.ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/** Counts down to the limit, or up when the server runs until it is stopped. Rests while nobody looks. */
@Composable
private fun SessionTime(clock: ServerClock, compact: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(SystemClock.elapsedRealtime(), clock, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { value = SystemClock.elapsedRealtime(); delay(1_000) }
        }
    }
    val left = clock.left(now)
    // Rounded up for what is left, so it never says zero too early, and down for what has passed.
    val time = if (left != null) serverCountdown(left) else serverCountdown(clock.ranFor(now) / 1_000 * 1_000)
    val label = stringResource(if (left != null) R.string.server_time_left else R.string.server_time_running)
    Column(Modifier.testTag("server-time").clearAndSetSemantics { contentDescription = "$label: $time" }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            time, style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.displaySmall).copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Black, letterSpacing = (-.5).sp, maxLines = 1
        )
        Text(label, style = MaterialTheme.typography.bodySmall)
        clock.part(now)?.let { part ->
            val shown by animateFloatAsState(part, tween(900), label = "Time left")
            val colors = LocalServerDetailColors.current
            Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(colors.card)) {
                Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(if (part < .1f) colors.error else colors.liveIcon))
            }
        }
    }
}
