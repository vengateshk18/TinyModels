package com.ai.tinymodels.feature.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap

internal fun launcherIconPreview(context: Context, icon: LauncherIcon, sizePx: Int): ImageBitmap? {
    val drawable = ContextCompat.getDrawable(context, icon.previewRes) ?: return null
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = Canvas(bitmap)
    // Let Android position the layers in its adaptive viewport. Draw them separately so
    // only the row's rounded square clips the artwork, not the device's launcher mask.
    drawable.setBounds(0, 0, sizePx, sizePx)
    if (drawable is AdaptiveIconDrawable) {
        drawable.background?.draw(canvas)
        drawable.foreground?.draw(canvas)
    } else {
        drawable.draw(canvas)
    }
    return bitmap.asImageBitmap()
}
