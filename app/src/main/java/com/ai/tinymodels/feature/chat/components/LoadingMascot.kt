package com.ai.tinymodels.feature.chat.components

import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import com.ai.tinymodels.feature.chat.model.MascotMood
import com.ai.tinymodels.feature.chat.model.mascotEyeOpenness
import com.ai.tinymodels.feature.chat.model.weightParticlePhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** A frame that reads well as a still picture when system animations are off. */
private const val STILL_FRAME_MS = 1_000L
private const val PARTICLES = 8

/**
 * "Tiny", the little robot that loads models. Its mood follows the engine
 * ([com.ai.tinymodels.feature.chat.model.mascotMood]): sleepy while the engine
 * wakes up, reading while weights stream in (glowing particles fly into it),
 * thinking through the long blocking load, and a happy hop when ready.
 *
 * Purely decorative: the dialog's text carries the meaning for screen readers.
 * Drawing reads the frame clock only in the draw phase, so animating never recomposes.
 */
@Composable
fun LoadingMascot(mood: MascotMood, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val animate = remember {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f) > 0f
    }
    val clock = remember { mutableLongStateOf(STILL_FRAME_MS) }
    if (animate) {
        LaunchedEffect(Unit) {
            val start = withInfiniteAnimationFrameMillis { it }
            while (true) withInfiniteAnimationFrameMillis { clock.longValue = it - start }
        }
    }
    val happy by animateFloatAsState(
        targetValue = if (mood == MascotMood.HAPPY) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow),
        label = "mascotHappy",
    )

    val scheme = MaterialTheme.colorScheme
    val palette = remember(scheme) {
        MascotPalette(
            bodyTop = lerp(scheme.primary, Color.White, 0.18f),
            bodyBottom = lerp(scheme.primary, Color.Black, 0.12f),
            ear = scheme.tertiary,
            // A dark face screen with bright eyes reads the same in light and dark themes.
            screen = lerp(scheme.primary, Color(0xFF0B0E1A), 0.78f),
            eye = lerp(scheme.primary, Color.White, 0.85f),
            glow = scheme.primary,
            spark = scheme.tertiary,
            bulb = lerp(scheme.tertiary, Color.White, 0.2f),
            cheek = Color(0xFFFF8FA3),
            shadow = scheme.onSurface,
        )
    }

    Canvas(modifier) {
        drawMascot(clock.longValue, mood, happy, palette)
    }
}

private class MascotPalette(
    val bodyTop: Color,
    val bodyBottom: Color,
    val ear: Color,
    val screen: Color,
    val eye: Color,
    val glow: Color,
    val spark: Color,
    val bulb: Color,
    val cheek: Color,
    val shadow: Color,
)

private fun DrawScope.drawMascot(t: Long, mood: MascotMood, happy: Float, p: MascotPalette) {
    val s = size.minDimension
    val cx = size.width / 2f
    val restY = size.height * 0.55f
    // Gentle float; a springy hop when the model is ready.
    val float = sin(t / 650.0).toFloat() * s * 0.022f
    val hop = -abs(sin(t / 240.0)).toFloat() * s * 0.06f
    val bob = float * (1f - happy) + hop * happy
    val cy = restY + bob

    // Soft breathing halo.
    val pulse = 0.8f + 0.2f * sin(t / 900.0).toFloat()
    val haloCenter = Offset(cx, restY)
    drawCircle(
        Brush.radialGradient(
            listOf(p.glow.copy(alpha = (0.30f + 0.12f * happy) * pulse), Color.Transparent),
            center = haloCenter,
            radius = s * 0.5f,
        ),
        radius = s * 0.5f,
        center = haloCenter,
    )

    // Ground shadow shrinks as the mascot rises.
    val lift = (-bob / (s * 0.06f)).coerceIn(0f, 1f)
    val shadowW = s * 0.36f * (1f - 0.3f * lift)
    drawOval(
        p.shadow.copy(alpha = 0.14f * (1f - 0.4f * lift)),
        topLeft = Offset(cx - shadowW / 2f, size.height * 0.9f),
        size = Size(shadowW, s * 0.05f),
    )

    drawParticles(t, mood, happy, cx, cy, s, p)

    val headW = s * 0.52f
    val headH = s * 0.42f
    val headTop = cy - headH / 2f

    // Antenna sways; its bulb pulses faster while the model thinks.
    val sway = sin(t / 700.0).toFloat() * 10f
    val bulbPulse = 0.6f + 0.4f * sin(t / if (mood == MascotMood.THINKING) 180.0 else 420.0).toFloat()
    rotate(sway, pivot = Offset(cx, headTop)) {
        val tip = Offset(cx, headTop - s * 0.11f)
        drawLine(p.bodyBottom, Offset(cx, headTop), tip, strokeWidth = s * 0.022f, cap = StrokeCap.Round)
        drawCircle(p.bulb.copy(alpha = 0.35f * bulbPulse), radius = s * 0.065f, center = tip)
        drawCircle(p.bulb, radius = s * 0.036f, center = tip)
    }

    // Ears.
    val earW = s * 0.06f
    val earH = s * 0.16f
    listOf(cx - headW / 2f - earW * 0.55f, cx + headW / 2f - earW * 0.45f).forEach { x ->
        drawRoundRect(p.ear, Offset(x, cy - earH / 2f), Size(earW, earH), CornerRadius(earW / 2f))
    }

    // Head with a little squash while hopping.
    val squash = 1f + 0.04f * happy * sin(t / 120.0).toFloat()
    scale(scaleX = squash, scaleY = 2f - squash, pivot = Offset(cx, cy + headH / 2f)) {
        drawRoundRect(
            Brush.verticalGradient(listOf(p.bodyTop, p.bodyBottom), startY = headTop, endY = headTop + headH),
            topLeft = Offset(cx - headW / 2f, headTop),
            size = Size(headW, headH),
            cornerRadius = CornerRadius(s * 0.13f),
        )
        val inset = s * 0.045f
        drawRoundRect(
            p.screen,
            topLeft = Offset(cx - headW / 2f + inset, headTop + inset),
            size = Size(headW - inset * 2f, headH - inset * 2f),
            cornerRadius = CornerRadius(s * 0.09f),
        )
        drawFace(t, mood, happy, cx, cy, s, p)
    }
}

private fun DrawScope.drawParticles(
    t: Long, mood: MascotMood, happy: Float, cx: Float, cy: Float, s: Float, p: MascotPalette,
) {
    val cycle = when (mood) {
        MascotMood.THINKING -> 1_250L
        MascotMood.WAKING -> 2_600L
        else -> 1_800L
    }
    val strength = if (mood == MascotMood.WAKING) 0.35f else 1f
    for (i in 0 until PARTICLES) {
        val phase = weightParticlePhase(t, i, PARTICLES, cycle)
        val angle = i * (2.0 * PI / PARTICLES) + t / 2_600.0
        // Loading: weights stream inward and vanish behind the head. Ready: sparks burst outward.
        val inward = s * (0.50f - 0.30f * phase)
        val outward = s * (0.24f + 0.30f * phase)
        val radius = inward + (outward - inward) * happy
        val fadeIn = sin(phase * PI).toFloat()
        val alpha = (fadeIn * (1f - happy) + (1f - phase) * happy) * strength
        val center = Offset(cx + cos(angle).toFloat() * radius, cy + sin(angle).toFloat() * radius * 0.82f)
        val color = if (i % 2 == 0) p.glow else p.spark
        val dot = s * 0.02f * (1f - 0.45f * phase * (1f - happy))
        drawCircle(color.copy(alpha = alpha * 0.35f), radius = dot * 2.2f, center = center)
        drawCircle(color.copy(alpha = alpha), radius = dot, center = center)
    }
}

private fun DrawScope.drawFace(
    t: Long, mood: MascotMood, happy: Float, cx: Float, cy: Float, s: Float, p: MascotPalette,
) {
    val eyeW = s * 0.075f
    val eyeH = s * 0.105f
    val eyeY = cy - s * 0.025f
    val gap = s * 0.11f
    val stroke = Stroke(width = s * 0.024f, cap = StrokeCap.Round)

    if (mood == MascotMood.HAPPY) {
        // ^ ^ eyes, a smile and blushing cheeks.
        listOf(cx - gap, cx + gap).forEach { ex ->
            drawArc(
                p.eye, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(ex - eyeW * 0.75f, eyeY - eyeW * 0.35f),
                size = Size(eyeW * 1.5f, eyeW * 1.3f), style = stroke,
            )
            drawCircle(p.cheek.copy(alpha = 0.5f * happy), radius = s * 0.03f, center = Offset(ex + (ex - cx) * 0.45f, cy + s * 0.06f))
        }
        drawArc(
            p.eye, startAngle = 20f, sweepAngle = 140f, useCenter = false,
            topLeft = Offset(cx - s * 0.06f, cy + s * 0.02f), size = Size(s * 0.12f, s * 0.08f), style = stroke,
        )
        return
    }

    val blink = mascotEyeOpenness(t)
    val open = when (mood) {
        MascotMood.WAKING -> blink * (0.28f + 0.12f * sin(t / 700.0).toFloat())
        else -> blink
    }
    val look = when (mood) {
        // Scans left to right like reading lines of weights.
        MascotMood.READING -> Offset(sin(t / 420.0).toFloat() * s * 0.022f, s * 0.008f)
        // Glances up and to the side while it thinks.
        MascotMood.THINKING -> Offset(s * 0.018f, -s * 0.02f)
        else -> Offset.Zero
    }
    listOf(cx - gap, cx + gap).forEach { ex ->
        val h = (eyeH * open).coerceAtLeast(s * 0.014f)
        val center = Offset(ex + look.x, eyeY + look.y)
        drawCircle(p.eye.copy(alpha = 0.18f), radius = eyeW * 1.1f, center = center)
        drawRoundRect(
            p.eye,
            topLeft = Offset(center.x - eyeW / 2f, center.y - h / 2f),
            size = Size(eyeW, h),
            cornerRadius = CornerRadius(eyeW / 2f),
        )
    }

    val mouthY = cy + s * 0.085f
    when (mood) {
        MascotMood.THINKING -> drawCircle(
            p.eye, radius = s * 0.017f, center = Offset(cx + s * 0.02f, mouthY), style = Stroke(width = s * 0.016f),
        )
        MascotMood.WAKING -> drawLine(
            p.eye.copy(alpha = 0.7f), Offset(cx - s * 0.018f, mouthY), Offset(cx + s * 0.018f, mouthY),
            strokeWidth = s * 0.016f, cap = StrokeCap.Round,
        )
        else -> drawLine(
            p.eye, Offset(cx - s * 0.035f, mouthY), Offset(cx + s * 0.035f, mouthY),
            strokeWidth = s * 0.018f, cap = StrokeCap.Round,
        )
    }
}
