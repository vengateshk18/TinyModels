package com.ai.tinymodels.feature.chat.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.feature.chat.model.ThinkingAnimationPolicy

/**
 * A small AI-appropriate thinking icon that pulses while the model is working.
 *
 * Uses the same [Icons.Filled.Psychology] "thinking" symbol already shown for
 * the model-thinking setting, with a soft scale + opacity pulse. The animation
 * math lives in [ThinkingAnimationPolicy] so it can be tested without Compose.
 */
@Composable
fun AiThinkingIcon(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = 16.dp
) {
    val transition = rememberInfiniteTransition(label = "aiThinking")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "aiThinkingPulse"
    )
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing)),
        label = "thinkingOrbit"
    )
    Box(
        modifier.size(size).drawBehind {
            val orbit = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            drawArc(tint, angle, 84f, false, style = orbit)
            drawArc(tint.copy(alpha = 0.48f), angle + 180f, 42f, false, style = orbit)
        },
        contentAlignment = Alignment.Center
    ) {
        val frame = ThinkingAnimationPolicy.frame(progress)
        Icon(
            imageVector = Icons.Filled.Psychology,
            contentDescription = null,
            modifier = Modifier.size(size * 0.8f).scale(frame.scale).alpha(frame.alpha),
            tint = tint
        )
    }
}
