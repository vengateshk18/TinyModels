package com.ai.tinymodels.feature.chat.wallpaper

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import com.ai.tinymodels.feature.chat.components.ChatImageFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Gallery renders max out at 1024 px, but a damaged/replaced file must obey the same bound. */
internal fun decodeCustomChatWallpaper(path: String): Bitmap? =
    ChatImageFiles.decodeFile(path, maxSize = 1024)

@Composable
internal fun CustomChatWallpaperLayer(path: String, modifier: Modifier = Modifier) {
    val image by produceState<ImageBitmap?>(null, path) {
        value = null
        value = withContext(Dispatchers.IO) {
            decodeCustomChatWallpaper(path)?.asImageBitmap()
        }
    }
    image?.let {
        Image(
            bitmap = it,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.alpha(wallpaperOpacity(MaterialTheme.colorScheme.background.luminance(), true))
        )
    }
}
