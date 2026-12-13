package com.ai.tinymodels.feature.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A living "keep chatting" badge: a liquid gradient blob that wobbles and slowly turns, a chat bubble
 * floating inside it with three typing dots hopping in turn, and sparkles twinkling around the edge.
 */
@Composable
internal fun ChatBlobEmblem(emblemSize: Dp = 72.dp, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val start = colors.primary
    val end = colors.tertiary
    val glow = lerp(colors.primary, colors.tertiary, .5f)
    val loop = rememberInfiniteTransition(label = "Chat blob")
    val wobble by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(5_200, easing = LinearEasing)), label = "Blob wobble")
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "Blob turn")
    val typing by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "Typing")
    val sparkle by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2_600, easing = LinearEasing)), label = "Sparkle")
    val float by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3_200, easing = LinearEasing)), label = "Bubble float")

    val entrance = remember { Animatable(.5f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }

    Canvas(modifier.size(emblemSize).graphicsLayer {
        scaleX = entrance.value
        scaleY = entrance.value
        alpha = ((entrance.value - .5f) * 2f).coerceIn(0f, 1f)
    }) {
        val radius = size.minDimension * .36f
        // Soft colored glow so the blob seems lit from inside.
        drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = .45f), Color.Transparent), center, radius * 1.45f),
            radius * 1.45f)

        rotate(turn) {
            drawPath(blobPath(center, radius, wobble), Brush.linearGradient(listOf(start, end), center - Offset(radius, radius),
                center + Offset(radius, radius)))
            // Gloss: a smaller, offset blob in translucent white.
            translate(-radius * .22f, -radius * .26f) {
                scale(.42f, center) {
                    drawPath(blobPath(center, radius, (wobble + .5f) % 1f), Color.White.copy(alpha = .22f))
                }
            }
        }

        val lift = sin(float * 2f * PI.toFloat()) * radius * .06f
        drawChatBubble(center + Offset(0f, lift), radius * .62f, colors.primary, typing)

        val spots = listOf(-.78f to -.62f, .82f to -.48f, .7f to .74f, -.86f to .5f)
        spots.forEachIndexed { index, (x, y) ->
            val shine = ChatBlobMotion.twinkle(sparkle, index)
            val point = center + Offset(x * radius * 1.32f, y * radius * 1.32f)
            drawSparkle(point, radius * (.09f + .1f * shine), (if (index % 2 == 0) Color.White else end).copy(alpha = .35f + .65f * shine))
        }
    }
}

private fun blobPath(center: Offset, radius: Float, time: Float): Path = Path().apply {
    val steps = 72
    for (step in 0..steps) {
        val theta = step * 2f * PI.toFloat() / steps
        val r = radius * ChatBlobMotion.radius(theta, time)
        val point = Offset(center.x + cos(theta) * r, center.y + sin(theta) * r)
        if (step == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
    }
    close()
}

/** A rounded speech bubble with a tail and three typing dots hopping in turn. */
private fun DrawScope.drawChatBubble(center: Offset, width: Float, ink: Color, typing: Float) {
    val height = width * .62f
    val topLeft = center - Offset(width / 2f, height / 2f)
    val bubble = Path().apply {
        addRoundRect(RoundRect(topLeft.x, topLeft.y, topLeft.x + width, topLeft.y + height, CornerRadius(height / 2f)))
        moveTo(topLeft.x + width * .2f, topLeft.y + height * .8f)
        lineTo(topLeft.x + width * .1f, topLeft.y + height * 1.22f)
        lineTo(topLeft.x + width * .42f, topLeft.y + height * .92f)
        close()
    }
    // A faint shadow under the bubble, then the bubble itself lifted slightly above it.
    drawPath(bubble, Color.Black.copy(alpha = .14f))
    translate(0f, -height * .06f) { drawPath(bubble, Color.White.copy(alpha = .96f)) }
    val dot = height * .13f
    repeat(3) { index ->
        val hop = ChatBlobMotion.dotLift(typing, index)
        val x = center.x + (index - 1) * dot * 3f
        val y = center.y - height * .06f - hop * height * .22f
        drawCircle(ink.copy(alpha = .55f + .45f * hop), dot * (1f + .15f * hop), Offset(x, y))
    }
}

/** A four-pointed star. */
private fun DrawScope.drawSparkle(center: Offset, reach: Float, color: Color) {
    val waist = reach * .28f
    val star = Path().apply {
        moveTo(center.x, center.y - reach)
        quadraticTo(center.x + waist * .4f, center.y - waist * .4f, center.x + reach, center.y)
        quadraticTo(center.x + waist * .4f, center.y + waist * .4f, center.x, center.y + reach)
        quadraticTo(center.x - waist * .4f, center.y + waist * .4f, center.x - reach, center.y)
        quadraticTo(center.x - waist * .4f, center.y - waist * .4f, center.x, center.y - reach)
        close()
    }
    drawPath(star, color)
}
