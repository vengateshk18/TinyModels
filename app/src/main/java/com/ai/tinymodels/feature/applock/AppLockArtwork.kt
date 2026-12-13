package com.ai.tinymodels.feature.applock

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class RibbonFrame(
    val crestX: Float,
    val crestY: Float,
    val leftY: Float,
    val rightY: Float
)

/** Normalized positions keep the crest clear of the wordmark on any screen width. */
internal fun ribbonFrame(phase: Float, bottom: Boolean): RibbonFrame {
    val angle = (phase % 1f) * 2.0 * kotlin.math.PI
    val drift = kotlin.math.cos(angle).toFloat()
    val lift = kotlin.math.sin(angle).toFloat()
    return if (bottom) {
        RibbonFrame(.39f - .055f * drift, .38f + .06f * lift, .64f - .11f * lift, .73f + .10f * drift)
    } else {
        RibbonFrame(.54f + .048f * drift, .255f + .058f * lift, .76f - .07f * lift, .54f + .055f * drift)
    }
}

internal fun countdownSweep(fraction: Float): Float =
    if (fraction.isFinite()) fraction.coerceIn(0f, 1f) * 360f else 0f

// Leave a transparent margin for filtering at the edge of the drawing layer.
internal fun ribbonGlowRadius(center: Float): Float = minOf(center, 1f - center) * .98f

private const val RIBBON_DURATION = 8300

/**
 * Two soft translucent folds and tapering threads of light. The clock is read
 * only while drawing: no layout or keypad recomposition on animation frames.
 * Compose's infinite transition observes the system animation duration scale;
 * the start and end have identical geometry, including when motion is off.
 */
@Composable
internal fun LockRibbon(modifier: Modifier, animated: Boolean = true, bottom: Boolean = false) {
    val palette = appLockPalette()
    val colors = palette.scheme
    val ribbon = palette.ribbon
    val cycle = if (animated) {
        rememberInfiniteTransition(label = "Lock ribbon").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(RIBBON_DURATION, easing = LinearEasing)),
            label = "Silk drift"
        )
    } else null

    Spacer(modifier.graphicsLayer().drawWithCache {
        val path = Path()
        val w = size.width
        val h = size.height
        val halo = Brush.radialGradient(
            listOf(colors.tertiary.copy(alpha = .27f), colors.primary.copy(alpha = .10f), Color.Transparent),
            center = Offset(w * .31f, h * .55f), radius = h * ribbonGlowRadius(.55f)
        )
        val indigo = Brush.radialGradient(
            listOf(colors.secondary.copy(alpha = .26f), Color.Transparent),
            center = Offset(w * .77f, h * .51f), radius = h * ribbonGlowRadius(.51f)
        )
        val silk = Brush.horizontalGradient(
            0f to ribbon[0].copy(alpha = .045f), .20f to ribbon[0].copy(alpha = .55f), .36f to ribbon[1],
            .59f to ribbon[2].copy(alpha = .83f), .79f to ribbon[3].copy(alpha = .75f), 1f to ribbon[4].copy(alpha = .15f)
        )
        val edge = Stroke(.85.dp.toPx())
        val strand = Stroke(.52.dp.toPx())
        val underglow = Stroke(4.dp.toPx())
        val film = Brush.horizontalGradient(
            0f to ribbon[2].copy(alpha = .08f), .33f to ribbon[0].copy(alpha = .15f),
            .62f to ribbon[3].copy(alpha = .13f), 1f to ribbon[4].copy(alpha = .16f)
        )
        onDrawBehind {
            val phase = cycle?.value ?: 0f
            val f = ribbonFrame(phase, bottom)
            val cx = f.crestX * w
            val cy = f.crestY * h
            val left = f.leftY * h
            val right = f.rightY * h
            val weave = kotlin.math.sin(phase * 2.0 * kotlin.math.PI).toFloat()
            drawRect(halo)
            drawRect(indigo)
            // A broad, dim return fold passes behind the brighter front edge.
            path.reset()
            path.moveTo(0f, left - h * .05f)
            if (bottom) {
                path.cubicTo(.24f*w, -.11f*h, .42f*w, .84f*h, .68f*w, .31f*h)
                path.cubicTo(.78f*w, (.17f + weave*.08f)*h, .9f*w, .12f*h, w, .20f*h)
                path.lineTo(w, h)
                path.lineTo(0f, h)
            } else {
                path.cubicTo(.26f*w, left + .29f*h, cx - .23f*w, cy, cx, cy + .07f*h)
                path.cubicTo(cx + .21f*w, cy + .1f*h, .78f*w, right + .23f*h, w, right)
                path.cubicTo(.75f*w, right + .32f*h, .51f*w, left - .12f*h, .26f*w, left + .1f*h)
                path.quadraticTo(.1f*w, left + .24f*h, 0f, left + .12f*h)
            }
            path.close()
            drawPath(path, film, alpha = if (bottom) 1f else .79f)

            // Reuse a single path and three cached brushes for the whole fan.
            // The crossed control handles make a folded textile, not parallel sine waves.
            for (index in 0..12) {
                val depth = index / 12f
                val x = cx + (.075f + .026f * weave) * w * depth
                val y = cy + depth * h * .13f
                path.reset()
                path.moveTo(0f, left + depth * .19f*h)
                path.cubicTo(
                    x * .46f, left + (.12f + .19f*depth)*h,
                    x * (.54f + .24f*depth), y - depth*.12f*h, x, y
                )
                path.cubicTo(
                    x + (w - x) * .48f, y + depth*.10f*h,
                    .77f*w, right + (.15f - .13f*depth)*h,
                    w, right - depth*.025f*h
                )
                if (index == 0) drawPath(path, silk, alpha = .064f, style = underglow)
                drawPath(
                    path, silk, alpha = if (index == 0) .78f else .29f - depth * .205f,
                    style = if (index == 0) edge else strand
                )
            }
        }
    })
}

private fun vector(data: String): Path = PathParser().parsePathString(data).toPath()

/** A 100-unit vector viewport. Polished edges and broad glows are cached by size. */
@Composable
internal fun LockBadge(modifier: Modifier, shield: Boolean = false, unlocked: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val pop = animateFloatAsState(if (unlocked) 1f else 0f, tween(240), label = "Lock opening")
    Spacer(modifier.graphicsLayer {
        scaleX = 1f + pop.value * .1f
        scaleY = scaleX
        rotationZ = pop.value * 6f
    }.drawWithCache {
        val face = if (shield) {
            vector("M50 4 C54 4 58 6 65 9 L87 17 Q94 20 94 28 L94 43 C94 70 76 86 54 95 Q50 97 46 95 C24 86 6 70 6 43 L6 28 Q6 20 13 17 L35 9 C42 6 46 4 50 4 Z")
        } else {
            vector("M42 6 Q50 2 58 6 L84 21 Q92 26 92 35 L92 65 Q92 74 84 79 L58 94 Q50 98 42 94 L16 79 Q8 74 8 65 L8 35 Q8 26 16 21 Z")
        }
        val glow = Brush.radialGradient(
            listOf(colors.primary.copy(alpha = .68f), colors.tertiary.copy(alpha = .32f), Color.Transparent),
            center = Offset(50f, 56f), radius = if (shield) 72f else 65f
        )
        val glass = Brush.verticalGradient(
            if (shield) listOf(lerp(colors.primaryContainer, colors.primary, .25f), colors.primaryContainer, lerp(colors.primaryContainer, colors.tertiaryContainer, .7f))
            else listOf(colors.surfaceContainerHighest.copy(alpha = .98f), colors.surface.copy(alpha = .99f), colors.surfaceContainerHigh.copy(alpha = .98f)),
            startY = 2f, endY = 98f
        )
        val bevel = Brush.linearGradient(
            listOf(colors.outline, colors.primary, colors.outlineVariant, colors.tertiary),
            start = Offset(16f, 9f), end = Offset(82f, 96f)
        )
        val haze = Brush.radialGradient(
            listOf(Color.Transparent, Color.Transparent, colors.primary.copy(alpha = .43f)),
            center = Offset(50f, 47f), radius = 47f
        )
        val shackle = vector("M39 44 V37 A11 11 0 0 1 61 37 V44")
        val body = vector("M37 42 H63 Q68 42 68 47 V66 Q68 71 63 71 H37 Q32 71 32 66 V47 Q32 42 37 42 Z")
        val keyhole = vector("M48 57 A4 4 0 1 1 52 57 V62 Q50 65 48 62 Z")
        val chrome = Brush.verticalGradient(
            listOf(lerp(colors.primary, colors.primaryContainer, .34f), colors.primary, lerp(colors.primary, colors.secondary, .35f)),
            startY = 40f, endY = 74f
        )
        val top = vector("M26 36 L49 23 Q50 22.5 51 23 L74 36 L50 49 Z")
        val left = vector("M25 39 L48.5 52 V78 L27 66 Q25 65 25 62 Z")
        val right = vector("M75 39 L51.5 52 V78 L73 66 Q75 65 75 62 Z")
        val crown = Brush.verticalGradient(
            listOf(colors.primaryContainer, lerp(colors.primaryContainer, colors.primary, .60f), colors.primary), 23f, 49f
        )
        val amethyst = Brush.linearGradient(
            listOf(lerp(colors.primary, colors.primaryContainer, .23f), colors.primary, lerp(colors.primary, colors.secondary, .5f)),
            start = Offset(21f, 53f), end = Offset(49f, 65f)
        )
        val violet = Brush.linearGradient(
            listOf(colors.tertiaryContainer, colors.tertiary, lerp(colors.tertiary, colors.onSurface, .20f)),
            start = Offset(58f, 46f), end = Offset(75f, 71f)
        )
        val extent = size.minDimension / 100f
        onDrawBehind {
            withTransform({
                translate((size.width - 100f*extent) / 2f, (size.height - 100f*extent) / 2f)
                scale(extent, extent, Offset.Zero)
            }) {
                drawCircle(glow, radius = 75f, center = Offset(50f, 56f), alpha = if (shield) .87f else .51f)
                drawPath(face, glass)
                drawPath(face, haze, alpha = if (shield) .9f else .36f)
                drawPath(face, bevel, style = Stroke(if (shield) 1.7f else 1.25f, join = StrokeJoin.Round))
                if (shield) {
                    drawPath(shackle, colors.onPrimaryContainer, style = Stroke(4.8f, cap = StrokeCap.Round))
                    drawPath(body, chrome)
                    drawPath(body, colors.primary, style = Stroke(1.35f))
                    drawPath(keyhole, colors.onPrimary)
                } else {
                    drawPath(top, crown)
                    drawPath(left, amethyst)
                    drawPath(right, violet)
                    drawPath(top, colors.onPrimary.copy(alpha = .36f), style = Stroke(.9f))
                    drawPath(left, colors.onPrimary.copy(alpha = .31f), style = Stroke(.9f))
                    drawPath(right, colors.onTertiary.copy(alpha = .42f), style = Stroke(.9f))
                }
            }
        }
    })
}

@Composable
internal fun LockCountdownRing(progress: Float, displayTime: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val sweep = animateFloatAsState(countdownSweep(progress), tween(450), label = "Time remaining")
    Box(
        modifier.aspectRatio(1f).drawWithCache {
            val diameter = size.minDimension * .88f
            val center = Offset(size.width / 2f, size.height / 2f)
            val inset = center - Offset(diameter/2f, diameter/2f)
            val bounds = Size(diameter, diameter)
            val width = diameter * .054f
            val rim = Brush.sweepGradient(
                listOf(colors.tertiary, lerp(colors.tertiary, colors.primary, .5f), colors.primary,
                    colors.secondary, colors.tertiary), center
            )
            val halo = Brush.radialGradient(
                0f to Color.Transparent, .59f to Color.Transparent, .79f to colors.primary.copy(alpha = .27f),
                .87f to colors.tertiary.copy(alpha = .26f), 1f to Color.Transparent,
                center = center, radius = diameter * .605f
            )
            val stroke = Stroke(width, cap = StrokeCap.Round)
            onDrawBehind {
                drawCircle(halo, radius = diameter * .605f)
                drawCircle(colors.outlineVariant, radius = diameter/2f, style = stroke)
                if (sweep.value > 0f) {
                    drawArc(rim, -90f, sweep.value, false, inset, bounds, style = stroke)
                }
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth(.68f)) {
            Icon(
                Icons.Outlined.HourglassEmpty, contentDescription = null,
                modifier = Modifier.size(26.dp), tint = colors.primary
            )
            Spacer(Modifier.height(6.dp))
            BasicText(
                text = displayTime,
                style = MaterialTheme.typography.headlineMedium.copy(
                    color = colors.onSurface, fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center, fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 29.sp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
