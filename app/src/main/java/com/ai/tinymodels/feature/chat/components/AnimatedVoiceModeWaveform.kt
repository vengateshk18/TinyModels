package com.ai.tinymodels.feature.chat.components

import com.ai.tinymodels.core.ui.rememberDecorLoop
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.ai.tinymodels.feature.chat.voice.VoiceModePolicy

/** The Voice Mode entry mark. This is decorative, not a live microphone signal. */
@Composable
internal fun AnimatedVoiceModeWaveform(
    color: Color,
    modifier: Modifier = Modifier,
    animated: Boolean = true
) {
    val phase = if (animated) {
        rememberDecorLoop(1_800)
    } else null

    Canvas(modifier) {
        val bars = 5
        val barWidth = size.width * 0.07f
        val gap = size.width * 0.075f
        val total = bars * barWidth + (bars - 1) * gap
        val startX = (size.width - total) / 2f
        val maxHeight = size.height * 0.46f
        val position = phase?.value ?: 0f
        repeat(bars) { index ->
            val fraction = VoiceModePolicy.waveBarFraction(index, bars, position, amplitude = 0.95f)
            val height = maxHeight * fraction
            drawRoundRect(
                color = color,
                topLeft = Offset(startX + index * (barWidth + gap), (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f)
            )
        }
    }
}
