package com.ai.tinymodels.feature.chat.components

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.ai.tinymodels.R
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp

internal enum class ChatToolbarIcon(val raw: Int) {
    CONTEXT(R.raw.chat_toolbar_context),
    INFERENCE(R.raw.chat_toolbar_inference)
}

@Composable
internal fun ChatToolbarGlyph(icon: ChatToolbarIcon, color: Color) {
    // Studio previews do not always have newly added runtime libraries loaded.
    if (LocalInspectionMode.current) StaticChatToolbarIcon(icon, color)
    else ChatToolbarMotionIcon(icon, color)
}

@Composable
internal fun StaticChatToolbarIcon(icon: ChatToolbarIcon, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val unit = size.width / 24
        val width = 1.65f * unit
        fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
        if (icon == ChatToolbarIcon.CONTEXT) {
            val outline = Path().apply {
                moveTo(4 * unit, 8 * unit)
                lineTo(12 * unit, 4 * unit)
                lineTo(20 * unit, 8 * unit)
                lineTo(12 * unit, 12 * unit)
                close()
                moveTo(4 * unit, 12 * unit)
                lineTo(12 * unit, 16 * unit)
                lineTo(20 * unit, 12 * unit)
                moveTo(4 * unit, 16 * unit)
                lineTo(12 * unit, 20 * unit)
                lineTo(20 * unit, 16 * unit)
            }
            drawPath(outline, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else {
            for ((index, x) in listOf(9f, 15f, 10f).withIndex()) {
                val y = 6f * (index + 1)
                drawLine(color, at(4f, y), at(x - 2.8f, y), width, cap = StrokeCap.Round)
                drawLine(color, at(x + 2.8f, y), at(20f, y), width, cap = StrokeCap.Round)
                drawCircle(color, radius = 2 * unit, center = at(x, y), style = Stroke(width))
            }
        }
    }
}
