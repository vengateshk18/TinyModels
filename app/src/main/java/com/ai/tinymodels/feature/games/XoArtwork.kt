package com.ai.tinymodels.feature.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoMark

/** All three sizes (poster, board and saved positions) share the same ink strokes. */
internal fun DrawScope.drawMark(mark: XoMark, at: Offset, span: Float, ink: Color, fraction: Float = 1f) {
    val width = span * .22f
    val radius = span / 2 - width / 2
    if (fraction <= 0f) return
    if (mark == XoMark.O) {
        drawArc(ink, -90f, fraction * 360f, false, at - Offset(radius, radius),
            Size(radius * 2, radius * 2), style = Stroke(width, cap = StrokeCap.Round))
    } else {
        fun slash(dx: Float, progress: Float) {
            if (progress <= 0f) return
            val offset = Offset(dx * radius, radius)
            drawLine(ink, at - offset, at - offset + offset * (2f * progress), width, StrokeCap.Round)
        }
        slash(1f, (fraction * 1.8f).coerceAtMost(1f))
        slash(-1f, ((fraction - .44f) / .56f).coerceIn(0f, 1f))
    }
}

@Composable
internal fun MarkIcon(mark: XoMark, modifier: Modifier, ink: Color) {
    Canvas(modifier) { drawMark(mark, center, size.minDimension * .8f, ink) }
}

@Composable
internal fun XoPoster(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(650)) }
    Canvas(modifier) {
        val unit = size.minDimension
        val origin = Offset(size.width * .52f, size.height * .49f)
        val ink = colors.inverseOnSurface
        val accent = colors.inversePrimary
        rotate(-14f, origin) {
            for (i in -4..4) {
                val offset = unit * .29f * i
                drawLine(ink.copy(alpha = .13f), origin + Offset(offset, -unit), origin + Offset(offset, unit), 1.dp.toPx())
                drawLine(ink.copy(alpha = .13f), origin + Offset(-unit, offset), origin + Offset(unit, offset), 1.dp.toPx())
            }
            val x = origin + Offset(-unit * .20f, -unit * .12f)
            val o = origin + Offset(unit * .19f, unit * .18f)
            // Offset outlines give the marks a printed, dimensional edge.
            for (step in 3 downTo 1) {
                val shift = Offset(1f, 1.4f) * (unit * .018f * step)
                drawMark(XoMark.X, x + shift, unit * .62f, colors.inverseSurface, reveal.value)
                drawMark(XoMark.X, x + shift, unit * .62f, accent.copy(alpha = .32f), reveal.value)
            }
            drawMark(XoMark.X, x, unit * .62f, accent, reveal.value)
            drawMark(XoMark.O, o + Offset(unit * .025f, unit * .035f), unit * .54f, colors.inverseSurface, reveal.value)
            drawMark(XoMark.O, o, unit * .54f, ink, reveal.value)
        }
    }
}

@Composable
internal fun PositionThumbnail(board: XoBoard, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val step = size.minDimension / 3f
        for (i in 1..2) {
            drawLine(colors.outlineVariant, Offset(i * step, 0f), Offset(i * step, step * 3))
            drawLine(colors.outlineVariant, Offset(0f, i * step), Offset(step * 3, i * step))
        }
        board.cells.forEachIndexed { index, mark ->
            if (mark != null) drawMark(mark, Offset((index % 3 + .5f) * step, (index / 3 + .5f) * step),
                step * .68f, if (mark == XoMark.X) colors.primary else colors.tertiary)
        }
    }
}
