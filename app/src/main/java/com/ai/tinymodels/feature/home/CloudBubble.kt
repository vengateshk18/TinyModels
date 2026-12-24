package com.ai.tinymodels.feature.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.core.ui.rememberDecorLoop
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Sizes in dp: a puff's radius, and the room around the text. */
internal const val CLOUD_PUFF = 23f
internal const val CLOUD_TEXT_X = 18f
internal const val CLOUD_TEXT_Y = 14f

/** One round part of the cloud. */
internal data class Puff(val x: Float, val y: Float, val r: Float)

/** Not every puff reaches the edge. That makes it a cloud and not a row of equal waves. */
private val DIPS = floatArrayOf(.20f, 0f, .14f, .03f, .19f)

private fun puffRadius(height: Float, puff: Float) = min(puff, height * .42f)

/** From here on inwards the cloud is solid. */
internal fun cloudInset(height: Float, puff: Float): Float = puffRadius(height, puff) * .56f

/** The puffs along all four sides. A larger text gets more of them; they keep their size. */
internal fun cloudPuffs(width: Float, height: Float, puff: Float): List<Puff> {
    val r = min(puffRadius(height, puff), width / 2)
    val across = max(1, ceil((width - 2 * r) / (1.5f * r)).toInt())
    val down = max(1, ceil((height - 2 * r) / (1.5f * r)).toInt())
    return buildList {
        for (index in 0..across) {
            val x = r + (width - 2 * r) * index / across
            val dipTop = if (index == 0 || index == across) DIPS[0] else DIPS[index % DIPS.size]
            val dipBottom = if (index == 0 || index == across) DIPS[3] else DIPS[(index + 2) % DIPS.size]
            // A low cloud has no room to dip.
            val room = max(0f, height - 2 * r)
            add(Puff(x, r + min(room, dipTop * r), r))
            add(Puff(x, height - r - min(room, dipBottom * r), r))
        }
        for (index in 1 until down) {
            val y = r + (height - 2 * r) * index / down
            val dip = DIPS[(index + 1) % DIPS.size] * r * .6f
            add(Puff(r + dip, y, r))
            add(Puff(width - r - dip, y, r))
        }
    }
}

internal object CloudShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val puff = CLOUD_PUFF * density.density
        val inset = min(cloudInset(size.height, puff), size.minDimension / 2)
        val core = Rect(inset, inset, size.width - inset, size.height - inset)
        val cloud = cloudPuffs(size.width, size.height, puff).fold(Path().apply { addRoundRect(RoundRect(core, CornerRadius(inset / 2))) }) { all, part ->
            Path.combine(PathOperation.Union, all, Path().apply { addOval(Rect(Offset(part.x, part.y), part.r)) })
        }
        return Outline.Generic(cloud)
    }
}

/** A thought of Tiny: a cloud that hovers a little, with two small puffs on the way to Tiny at its end. */
@Composable
internal fun CloudBubble(onClick: (() -> Unit)?, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hover by rememberDecorLoop(3_200, reverse = true, easing = FastOutSlowInEasing)
    val light = lerp(colors.surface, colors.primaryContainer, .22f)
    val deep = lerp(colors.surface, colors.primaryContainer, .72f)
    val line = lerp(colors.primaryContainer, colors.primary, .22f)
    Row(
        modifier.graphicsLayer { translationY = (hover - .5f) * 4.dp.toPx() }
            .drawBehind {
                // The nearer to Tiny, the smaller, and each one follows the cloud a little later.
                for ((x, y, r) in listOf(Triple(6f, .60f, 5.5f), Triple(17f, .46f, 3.2f))) {
                    val middle = Offset(size.width + x.dp.toPx(), size.height * y + (.5f - hover) * (x / 5).dp.toPx())
                    drawCircle(deep, r.dp.toPx(), middle)
                    drawCircle(line, r.dp.toPx(), middle, style = Stroke(1.dp.toPx()))
                }
            }
            .clip(CloudShape).background(Brush.verticalGradient(listOf(light, deep))).border(1.dp, line, CloudShape)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .padding(horizontal = CLOUD_TEXT_X.dp, vertical = CLOUD_TEXT_Y.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, content = content
    )
}
