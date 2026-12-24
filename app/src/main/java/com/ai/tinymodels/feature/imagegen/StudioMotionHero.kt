package com.ai.tinymodels.feature.imagegen

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Studio's decorative silk and original picture mark, inspired by App Lock.
 * State is read in draw, with cached brushes and paths: no layout changes on a frame.
 */
@Composable
internal fun StudioMotionHero(
    stage: StudioMotionStage,
    modifier: Modifier,
    benchmark: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val phase = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(stage, benchmark, lifecycle) {
        if (stage == StudioMotionStage.Still || benchmark) return@LaunchedEffect
        val scale = currentCoroutineContext()[MotionDurationScale]
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { scale?.scaleFactor ?: 1f }.collectLatest { durationScale ->
                val millis = studioCycleMillis(stage, durationScale, benchmark)
                if (millis == null) {
                    phase.floatValue = 0f
                    return@collectLatest
                }
                // Resume from the last visible pose without counting the time in the background.
                val period = millis * 1_000_000L
                val first = withFrameNanos { it } - (phase.floatValue * period).toLong()
                var lastDraw = first
                while (isActive) {
                    withFrameNanos { now ->
                        if (now - lastDraw >= 30_000_000L) {
                            phase.floatValue = ((now - first) % period).toFloat() / period
                            lastDraw = now
                        }
                    }
                }
            }
        }
    }

    Spacer(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawWithCache onDrawBehind {}
        val vivid = stage == StudioMotionStage.Drawing && !benchmark
        val mid = Offset(w * .50f, h * .49f)
        val badge = minOf(w * .30f, h * .52f)
        val glow = Brush.radialGradient(
            listOf(colors.primary.copy(alpha = if (vivid) .29f else .18f),
                colors.tertiary.copy(alpha = .08f), Color.Transparent),
            center = mid, radius = minOf(w, h) * .63f,
        )
        val silk = Brush.horizontalGradient(
            0f to colors.tertiary.copy(alpha = .02f),
            .18f to colors.tertiary.copy(alpha = .65f),
            .43f to colors.primary,
            .68f to colors.secondary,
            .85f to colors.tertiary.copy(alpha = .76f),
            1f to colors.primary.copy(alpha = .02f),
            endX = w,
        )
        val fill = Brush.verticalGradient(
            listOf(lerp(colors.surfaceContainerHighest, colors.primaryContainer, .62f), colors.surfaceContainer),
            startY = mid.y - badge / 2f, endY = mid.y + badge / 2f,
        )
        val edge = Brush.linearGradient(
            listOf(colors.primary, colors.outlineVariant, colors.tertiary),
            start = mid - Offset(badge / 2f, badge / 2f), end = mid + Offset(badge / 2f, badge / 2f),
        )
        val ribbon = Path()
        val mountains = Path().apply {
            moveTo(mid.x - badge * .22f, mid.y + badge * .08f)
            lineTo(mid.x - badge * .087f, mid.y - badge * .067f)
            lineTo(mid.x + badge * .008f, mid.y + badge * .018f)
            lineTo(mid.x + badge * .071f, mid.y - badge * .037f)
            lineTo(mid.x + badge * .22f, mid.y + badge * .10f)
        }
        val sparkleX = mid.x + badge * .52f
        val sparkleY = mid.y - badge * .38f
        val sparkle = Path().apply {
            moveTo(sparkleX, sparkleY - badge * .13f)
            quadraticTo(sparkleX + badge * .024f, sparkleY - badge * .024f, sparkleX + badge * .13f, sparkleY)
            quadraticTo(sparkleX + badge * .024f, sparkleY + badge * .024f, sparkleX, sparkleY + badge * .13f)
            quadraticTo(sparkleX - badge * .024f, sparkleY + badge * .024f, sparkleX - badge * .13f, sparkleY)
            quadraticTo(sparkleX - badge * .024f, sparkleY - badge * .024f, sparkleX, sparkleY - badge * .13f)
            close()
        }
        val thread = Stroke(.78f * density, cap = StrokeCap.Round)
        val leadingThread = Stroke(1.25f * density, cap = StrokeCap.Round)
        val underglow = Stroke(5f * density, cap = StrokeCap.Round)
        val bevel = Stroke(1.15f * density)
        val glyph = Stroke(badge * .031f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val shadowTopLeft = Offset(mid.x - badge * .54f, mid.y - badge * .43f)
        val badgeTopLeft = Offset(mid.x - badge * .50f, mid.y - badge * .50f)
        val badgeFrame = Offset(mid.x - badge * .26f, mid.y - badge * .20f)
        val fullBadge = Size(badge, badge)
        val fullCorner = CornerRadius(badge * .29f)
        onDrawBehind {
            val angle = phase.floatValue * 2.0 * PI
            val lift = sin(angle).toFloat()
            val drift = cos(angle).toFloat()
            drawRect(colors.surface)
            drawRect(glow)
            val amplitude = if (vivid) .115f else .054f
            for (index in 0..9) {
                val depth = index / 9f
                val left = h * (.63f + depth * .19f + amplitude * lift)
                val right = h * (.49f + depth * .12f + amplitude * drift)
                val foldX = w * (.48f + drift * .08f + depth * .06f)
                val foldY = h * (.36f + depth * (if (vivid) .27f else .17f) - amplitude * lift)
                ribbon.reset()
                ribbon.moveTo(0f, left)
                ribbon.cubicTo(w * .21f, left + h * .18f, foldX - w * .14f, foldY, foldX, foldY)
                ribbon.cubicTo(foldX + w * .19f, foldY - h * .14f * depth, w * .78f, right + h * .09f, w, right)
                if (index == 0) drawPath(ribbon, silk, alpha = if (vivid) .20f else .11f, style = underglow)
                drawPath(ribbon, silk, alpha = if (index == 0) {
                    if (vivid) .88f else .64f
                } else {
                    (if (vivid) .49f else .34f) - depth * .23f
                }, style = if (index == 0) leadingThread else thread)
            }
            translate(top = h * (if (vivid) .04f else .022f) * lift) {
                drawRoundRect(colors.primary.copy(alpha = .10f), shadowTopLeft, Size(badge * 1.08f, badge * 1.05f), fullCorner)
                drawRoundRect(fill, badgeTopLeft, fullBadge, fullCorner)
                drawRoundRect(edge, badgeTopLeft, fullBadge, fullCorner, style = bevel)
                drawRoundRect(colors.onSurface, badgeFrame, Size(badge * .52f, badge * .40f),
                    CornerRadius(badge * .07f), style = glyph)
                drawPath(mountains, colors.onSurface, style = glyph)
                drawCircle(colors.primary, badge * .038f, mid + Offset(badge * .12f, -badge * .108f))
                drawPath(sparkle, colors.primary, alpha = if (vivid) .88f + lift * .12f else .82f)
            }
        }
    })
}
