package com.ai.tinymodels.feature.imagegen

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ai.tinymodels.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * The whole page while an image is being made: a living canvas that clears as steps complete,
 * a ring that only shows a number once one is measured, and a friendly line that changes.
 */
@Composable
internal fun StudioProgressStage(active: StudioState.Active, prompt: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val elapsed by produceState(0L, active.id, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                value = (System.nanoTime() - active.startedNs).coerceAtLeast(0L) / 1_000_000_000L
                delay(500)
            }
        }
    }
    val tick by produceState(0, active.id, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                delay(3_400)
                value++
            }
        }
    }
    val generating = active.phase == StudioPhase.GENERATING
    val fraction = studioShownProgress(generating, active.step, active.totalSteps)
    val shown by animateFloatAsState(fraction ?: 0f, spring(stiffness = Spring.StiffnessVeryLow), label = "Render progress")
    val completed = if (generating) studioCompletedSteps(active.step, active.totalSteps) else null
    val wait = studioWaitMessage(active.phase, fraction, tick)

    val canvas: @Composable (Modifier) -> Unit = { size ->
        Box(size.aspectRatio(1f).clip(RoundedCornerShape(32.dp)), contentAlignment = Alignment.Center) {
            StudioDreamCanvas(
                progress = { if (fraction == null) 0f else shown },
                animate = !active.benchmark,
                modifier = Modifier.fillMaxSize(),
            )
            Surface(shape = CircleShape, color = colors.surface.copy(alpha = .78f), modifier = Modifier.size(124.dp)) {}
            if (fraction != null) {
                CircularProgressIndicator(
                    progress = { shown }, modifier = Modifier.size(112.dp), strokeWidth = 7.dp,
                    trackColor = colors.onSurface.copy(alpha = .10f), strokeCap = StrokeCap.Round,
                )
            } else {
                CircularProgressIndicator(
                    Modifier.size(112.dp), strokeWidth = 7.dp,
                    trackColor = colors.onSurface.copy(alpha = .10f), strokeCap = StrokeCap.Round,
                )
            }
            AnimatedContent(
                targetState = fraction != null,
                transitionSpec = { (fadeIn(tween(260)) + scaleIn(initialScale = .7f)) togetherWith fadeOut(tween(120)) },
                label = "Ring centre",
            ) { measured ->
                if (measured) {
                    Text(stringResource(R.string.common_percent, (shown * 100).toInt()),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                } else {
                    val breath = rememberInfiniteTransition(label = "Ring sparkle")
                    val pulse by breath.animateFloat(
                        .86f, 1.08f, infiniteRepeatable(tween(1_100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                        label = "Ring pulse",
                    )
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(34.dp).graphicsLayer {
                        scaleX = pulse
                        scaleY = pulse
                    }, tint = colors.primary)
                }
            }
        }
    }
    val status: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            AnimatedContent(
                targetState = wait,
                transitionSpec = {
                    (slideInVertically(tween(380)) { it / 2 } + fadeIn(tween(380, delayMillis = 80)))
                        .togetherWith(slideOutVertically(tween(260)) { -it / 2 } + fadeOut(tween(200)))
                },
                label = "Wait message",
            ) { line ->
                Text(
                    stringResource(waitText(line)),
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StudioPill(Icons.Outlined.Timer, stringResource(R.string.image_studio_time, elapsed.toDouble()))
                if (completed != null) {
                    StudioPill(Icons.Outlined.Layers, stringResource(R.string.image_wait_step, completed, active.totalSteps), emphasis = true)
                }
            }
            val bar = Modifier.widthIn(max = 440.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50))
            if (fraction != null) {
                LinearProgressIndicator(progress = { shown }, modifier = bar, trackColor = colors.surfaceContainerHighest,
                    drawStopIndicator = {})
            } else {
                LinearProgressIndicator(bar, trackColor = colors.surfaceContainerHighest)
            }
            if (!active.benchmark && prompt.isNotBlank()) {
                Text(
                    "\u201C" + prompt.trim() + "\u201D",
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val side = minOf(maxWidth * .42f, 360.dp)
        if (maxWidth >= 600.dp) {
            // Landscape and tablets: the canvas sits beside the status instead of pushing it off screen.
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                canvas(Modifier.width(side))
                Box(Modifier.weight(1f)) { status() }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                canvas(Modifier.widthIn(max = 440.dp).fillMaxWidth())
                status()
            }
        }
    }
}

@StringRes
private fun waitText(wait: StudioWait): Int = when (wait) {
    StudioWait.WakingUp -> R.string.image_wait_waking
    StudioWait.LoadingMemory -> R.string.image_wait_memory
    StudioWait.SitTight -> R.string.image_wait_sit_tight
    StudioWait.Sketching -> R.string.image_wait_sketching
    StudioWait.OnDevice -> R.string.image_wait_on_device
    StudioWait.Colors -> R.string.image_wait_colors
    StudioWait.Details -> R.string.image_wait_details
    StudioWait.AlmostThere -> R.string.image_wait_almost
    StudioWait.Checking -> R.string.image_studio_checking
    StudioWait.Saving -> R.string.image_studio_saving
    StudioWait.Stopping -> R.string.image_studio_stopping
}

/**
 * Soft colour clouds drift behind a frosted veil that thins as steps complete, with a light sweep
 * and twinkles. Every animated value is read in the draw phase, so nothing recomposes per frame.
 * A benchmark draws one still frame so decoration never competes with the measurement.
 */
@Composable
private fun StudioDreamCanvas(progress: () -> Float, animate: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val clock: () -> Triple<Float, Float, Float> = if (animate) {
        val motion = rememberInfiniteTransition(label = "Dream")
        val drift by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "Dream drift")
        val sweep by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(2_800, easing = FastOutSlowInEasing)), label = "Dream sweep")
        val twinkle by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = LinearEasing)), label = "Dream twinkle")
        ({ Triple(drift, sweep, twinkle) })
    } else ({ Triple(.15f, .5f, .3f) })
    Spacer(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val reach = max(w, h)
        val palette = listOf(colors.primary, colors.tertiary, colors.secondary, colors.inversePrimary, colors.tertiary)
        // Fixed pseudo-random sparkle positions, stable across frames.
        val stars = List(22) { i ->
            Offset(((sin(i * 12.9898) * 43758.5453) % 1.0).let { if (it < 0) it + 1 else it }.toFloat(),
                ((sin(i * 78.233) * 12543.123) % 1.0).let { if (it < 0) it + 1 else it }.toFloat())
        }
        onDrawBehind {
            val (drift, sweep, twinkle) = clock()
            val p = progress().coerceIn(0f, 1f)
            drawRect(colors.surfaceContainerHigh)
            val angle = drift * 2f * PI.toFloat()
            palette.forEachIndexed { i, tone ->
                val a = angle * (if (i % 2 == 0) 1f else -1f) + i * 1.2566f
                val center = Offset(
                    w * (.5f + .30f * cos(a + i)),
                    h * (.5f + .28f * sin(a * .8f + i * .7f)),
                )
                val radius = reach * (.40f + .07f * sin(a * 1.3f))
                drawCircle(
                    Brush.radialGradient(listOf(tone.copy(alpha = .78f), tone.copy(alpha = .22f), tone.copy(alpha = 0f)), center, radius),
                    radius, center,
                )
            }
            // The veil lifts as the image develops.
            drawRect(colors.surface.copy(alpha = .30f * (1f - p)))
            val band = h * (sweep * 1.5f - .25f)
            drawRect(Brush.verticalGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = .14f), Color.Transparent),
                startY = band - h * .14f, endY = band + h * .14f,
            ))
            stars.forEachIndexed { i, star ->
                val glow = ((sin((twinkle + i * .37f) * 2f * PI.toFloat()) + 1f) / 2f)
                drawCircle(
                    Color.White.copy(alpha = .10f + .55f * glow),
                    radius = (1.1f + 2f * glow) * density,
                    center = Offset(star.x * w, star.y * h),
                )
            }
        }
    })
}
