package com.ai.tinymodels.feature.chat.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal data class ChatStarterPose(
    val lift: Float,
    val signalX: Float,
    val signalY: Float,
    val eyeHeight: Float,
)

internal fun chatStarterPose(phase: Float): ChatStarterPose {
    val cycle = phase % 1f
    val angle = cycle * 2 * PI
    val blink = (1f - kotlin.math.abs(cycle - .72f) / .025f).coerceAtLeast(0f)
    return ChatStarterPose(
        lift = (3 * (1 - cos(angle))).toFloat(),
        signalX = (64 + 34 * cos(angle)).toFloat(),
        signalY = (21 + 8 * sin(angle)).toFloat(),
        eyeHeight = 13f - 10f * blink,
    )
}

@Composable
internal fun ChatStarterAvatar(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // Compose's transition clock respects the system animator duration scale.
    val phase = if (LocalInspectionMode.current) null else {
        rememberInfiniteTransition(label = "Tiny core").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing)),
            label = "Hover and orbit",
        )
    }
    Spacer(
        modifier.size(84.dp).drawWithCache {
            val shell = lerp(colors.primary, colors.primaryContainer, .28f)
            val top = lerp(shell, Color.White, .56f)
            val side = lerp(shell, Color.Black, .34f)
            val face = lerp(colors.primary, Color.Black, .81f)
            val pixels = lerp(colors.tertiary, Color.White, .72f)
            val scale = size.minDimension / 128f
            fun path(data: String) = PathParser().parsePathString(data).toPath()

            // The badge's three planes form a little floating inference core.
            val body = path("M19 49 Q19 42 26 39 L55 28 Q61 26 68 28 L104 38 Q110 40 110 47 V81 Q110 88 104 92 L82 105 Q77 108 70 106 L26 94 Q19 92 19 84 Z")
            val lid = path("M21 42 Q23 40 26 39 L55 28 Q61 26 68 28 L104 38 Q107 39 108 41 L76 55 Z")
            val vent = path("M76 55 L108 41 Q110 43 110 47 V81 Q110 88 104 92 L82 105 Q79 107 76 107 Z")
            val panel = path("M25 58 Q25 50 33 52 L62 59 Q70 61 70 69 V89 Q70 98 62 96 L33 88 Q25 86 25 78 Z")
            val smile = path("M42 78 Q47 85 54 81")
            val spark = path("M10 24 Q11 32 17 33 Q11 34 10 41 Q9 34 3 33 Q9 32 10 24 Z")
            onDrawBehind {
                val pose = chatStarterPose(phase?.value ?: 0f)
                translate(center.x - 64 * scale, center.y - 64 * scale) {
                    withTransform({ scale(scale, scale, Offset.Zero) }) {
                        val radius = 30 - pose.lift
                        drawOval(
                            colors.primary.copy(alpha = .18f),
                            Offset(64 - radius, 113f),
                            Size(radius * 2, 8f),
                        )
                        drawPath(spark, colors.tertiary)
                        translate(104f, 49f) { drawPath(spark, colors.primary) }
                        translate(top = -pose.lift) {
                            drawPath(body, shell)
                            drawPath(lid, top)
                            drawPath(vent, side)
                            drawPath(panel, face)
                            repeat(2) { i ->
                                drawOval(
                                    pixels,
                                    Offset(33f + i * 22, 68f + i * 5 - pose.eyeHeight / 2),
                                    Size(7f, pose.eyeHeight),
                                )
                            }
                            drawPath(smile, pixels, style = Stroke(3f))
                            repeat(3) { i ->
                                drawCircle(top, 2.3f, Offset(86f + 7 * i, 84f - 4 * i))
                            }
                            drawOval(colors.primary, Offset(30f, 13f), Size(68f, 16f), style = Stroke(2f))
                            val signal = Offset(pose.signalX, pose.signalY)
                            drawCircle(colors.tertiary.copy(alpha = .22f), 10f, signal)
                            drawCircle(colors.tertiary, 6f, signal)
                            drawCircle(colors.onTertiary, 2.8f, signal)
                        }
                    }
                }
            }
        },
    )
}
