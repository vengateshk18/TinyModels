package com.ai.tinymodels.feature.server

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import kotlinx.coroutines.currentCoroutineContext

internal val LocalServerDetailColors = staticCompositionLocalOf<ServerDetailColors> {
    error("Missing server detail colors")
}

@Composable
internal fun ServerDetailCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalServerDetailColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.line),
        color = colors.card,
        contentColor = colors.ink,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun ServerCardLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = LocalServerDetailColors.current.soft,
        fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun ServerStateTitle(title: String, content: @Composable (String) -> Unit) {
    val lift = with(LocalDensity.current) { 4.dp.roundToPx() }
    AnimatedContent(
        targetState = title,
        transitionSpec = {
            ((fadeIn(tween(180, easing = LinearOutSlowInEasing)) +
                slideInVertically(tween(180, easing = LinearOutSlowInEasing)) { lift })
                .togetherWith(fadeOut(tween(90)))).using(null)
        },
        label = "server state",
        content = { current -> content(current) },
    )
}

@Composable
internal fun ServerMotionHero(
    phase: ServerHeroPhase,
    model: ServerModel?,
    running: ServerState.Running?,
    error: String?,
    showProgress: Boolean,
) {
    val colors = LocalServerDetailColors.current
    val title = when (phase) {
        ServerHeroPhase.CATALOG -> stringResource(R.string.server_catalog_loading)
        ServerHeroPhase.EMPTY -> stringResource(R.string.server_motion_empty)
        ServerHeroPhase.READY -> stringResource(R.string.server_motion_ready)
        ServerHeroPhase.LOADING -> if (model == null) stringResource(R.string.server_loading)
            else stringResource(R.string.server_loading_named, model.name)
        ServerHeroPhase.CONNECTING -> stringResource(R.string.server_motion_connecting)
        ServerHeroPhase.LIVE -> stringResource(R.string.server_active)
        ServerHeroPhase.START_ERROR -> stringResource(R.string.server_failed)
        ServerHeroPhase.STOPPING -> stringResource(R.string.server_stopping)
        ServerHeroPhase.STOPPED -> stringResource(R.string.server_stopped)
    }
    val hint = when (phase) {
        ServerHeroPhase.CATALOG -> null
        ServerHeroPhase.EMPTY -> stringResource(R.string.server_no_models)
        ServerHeroPhase.READY -> stringResource(R.string.server_motion_choose_access)
        ServerHeroPhase.LOADING -> stringResource(R.string.server_motion_preparing)
        ServerHeroPhase.CONNECTING -> stringResource(R.string.server_motion_connecting_hint)
        ServerHeroPhase.LIVE -> running?.let { if (it.expiresAtElapsedMs == null) stringResource(it.access.label()) else null }
        ServerHeroPhase.START_ERROR -> error
        ServerHeroPhase.STOPPING -> stringResource(R.string.server_motion_stopping_hint)
        ServerHeroPhase.STOPPED -> stringResource(R.string.server_motion_stopped_hint)
    }
    val hero = colors.hero(phase)
    val heroColor by animateColorAsState(
        hero.container,
        tween(220), label = "server hero color",
    )
    val icon = when (phase) {
        ServerHeroPhase.EMPTY -> Icons.Filled.AddCircleOutline
        ServerHeroPhase.LOADING, ServerHeroPhase.CONNECTING -> Icons.Filled.Sync
        ServerHeroPhase.LIVE -> Icons.Filled.FiberManualRecord
        ServerHeroPhase.START_ERROR -> Icons.Filled.ErrorOutline
        ServerHeroPhase.STOPPING -> Icons.Filled.Stop
        else -> Icons.Filled.Dns
    }
    Surface(
        Modifier.fillMaxWidth().testTag("server-status-hero"),
        shape = RoundedCornerShape(18.dp), color = heroColor, contentColor = hero.content,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Row(
            Modifier.heightIn(min = 104.dp).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(Modifier.size(38.dp), shape = RoundedCornerShape(12.dp), color = colors.card) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(22.dp), tint = when (phase) {
                        ServerHeroPhase.LIVE -> colors.liveIcon
                        ServerHeroPhase.START_ERROR -> colors.error
                        else -> colors.accent
                    })
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    ServerStateTitle(title) { label ->
                        Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.bodyMedium)
                }
                running?.expiresAtElapsedMs?.let { RemainingTime(it, hero.content) }
                if (showProgress) {
                    ServerMotionMeter(
                        label = title,
                        modifier = Modifier.padding(top = 5.dp).testTag("server-status-progress"),
                    )
                }
            }
        }
    }
}

/** Preview's 32%-wide carriage traverses the track; it never implies measurable progress. */
@Composable
internal fun ServerMotionMeter(label: String, modifier: Modifier = Modifier) {
    val colors = LocalServerDetailColors.current
    var moving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val scale = currentCoroutineContext()[MotionDurationScale]
        snapshotFlow { (scale?.scaleFactor ?: 1f) > 0f }.collect { moving = it }
    }
    val position = if (moving) {
        val transition = rememberInfiniteTransition(label = "server inference meter")
        val value by transition.animateFloat(
            initialValue = -.032f, targetValue = .724f,
            animationSpec = infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "indeterminate position",
        )
        value
    } else .34f
    Canvas(modifier.fillMaxWidth().height(4.dp).semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }) {
        val ends = CornerRadius(size.height / 2f)
        drawRoundRect(colors.line, cornerRadius = ends)
        clipRect { drawRoundRect(colors.accent, topLeft = Offset(size.width * position, 0f),
            size = Size(size.width * .32f, size.height), cornerRadius = ends) }
    }
}

@Composable
internal fun ServerButtonLabel(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}
