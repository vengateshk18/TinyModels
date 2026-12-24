package com.ai.tinymodels.feature.chat.wallpaper

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.domain.model.ChatWallpaper

/** Special backgrounds add a soft theme-coloured wash; text contrast is tested against it. */
internal const val SPECIAL_WASH_ALPHA = 0.04f

internal fun wallpaperOpacity(baseLuminance: Float, hasTile: Boolean): Float = when {
    !hasTile -> 0f
    baseLuminance < 0.5f -> 0.09f
    else -> 0.06f
}

internal fun decodeChatWallpaperTile(resources: Resources, @DrawableRes tileRes: Int?): Bitmap? {
    if (tileRes == null || tileRes == 0) return null
    return try {
        BitmapFactory.decodeResource(resources, tileRes)
    } catch (_: Resources.NotFoundException) {
        null
    }
}

/** Decorative sibling behind the conversation. The caller sets its viewport and paints the base. */
@Composable
internal fun ChatWallpaperLayer(
    wallpaper: ChatWallpaper,
    baseColor: Color,
    modifier: Modifier = Modifier,
    tileSize: Dp = 168.dp,
) {
    val tileRes = wallpaper.tileRes ?: return
    val resources = LocalResources.current
    val tile = remember(resources, tileRes) { decodeChatWallpaperTile(resources, tileRes) }
    val opacity = wallpaperOpacity(baseColor.luminance(), hasTile = tile != null)
    if (tile == null) return
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = opacity).toArgb()

    val washInk = if (wallpaper.special) {
        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary).map { it.copy(alpha = SPECIAL_WASH_ALPHA) }
    } else null

    Box(modifier.drawWithCache {
        val wash = washInk?.let { Brush.linearGradient(it) }
        val period = tileSize.toPx()
        val scale = Matrix().apply { setScale(period / tile.width, period / tile.height) }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
                setLocalMatrix(scale)
            }
            colorFilter = PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN)
        }
        onDrawBehind {
            clipRect {
                wash?.let { drawRect(it) }
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
                }
            }
        }
    })
}
