package com.ai.tinymodels.feature.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.scale

@Composable
internal fun StreakFlame(modifier: Modifier = Modifier) {
    val tint = LocalContentColor.current
    val transition = rememberInfiniteTransition(label = "streakFlame")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2_000, easing = LinearEasing)),
        label = "streakFlamePhase"
    )

    Canvas(modifier) {
        val sway = streakSway(phase)
        val rise = (streakPulse(phase) - 1f) * 14f
        val tipX = 12f + sway
        val tipY = 2.8f - rise
        val coreX = 11.5f + sway * 0.25f
        val coreY = 12.3f - rise * 0.45f

        // Keep the rounded base anchored while the tips stretch and curl.
        val flame = Path().apply {
            fillType = PathFillType.EvenOdd
            moveTo(tipX, tipY)
            cubicTo(tipX + 3.3f, tipY + 2.1f, 17.7f, 8.5f, 16.6f, 12.1f)
            cubicTo(18.1f, 11.7f, 19.2f, 10.6f, 19.1f, 8.6f)
            cubicTo(21.1f, 10.8f, 22f, 13.7f, 21.7f, 16.5f)
            cubicTo(21.2f, 20.2f, 17.3f, 22.8f, 12f, 22.8f)
            cubicTo(6.4f, 22.8f, 2.8f, 20f, 2.6f, 16f)
            cubicTo(2.3f, 12.8f, 4.4f, 10.4f, 7f, 8f)
            cubicTo(6.8f, 10.1f, 7.5f, 11.7f, 8.6f, 12.4f)
            cubicTo(8.5f, 8.5f, tipX - 0.5f, tipY + 4.7f, tipX, tipY)
            close()

            moveTo(coreX, coreY)
            cubicTo(coreX + 1.6f, coreY + 2.7f, 16.1f, 15.8f, 16.1f, 17.9f)
            cubicTo(16.1f, 20f, 14.4f, 21.2f, 12f, 21.2f)
            cubicTo(9.6f, 21.2f, 8f, 19.8f, 8f, 17.9f)
            cubicTo(8f, 15.9f, coreX - 1.3f, coreY + 3.1f, coreX, coreY)
            close()
        }
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            drawPath(flame, tint)
        }
    }
}
