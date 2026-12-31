package com.ai.tinymodels.feature.chat.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.ai.tinymodels.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Photo helpers shared by the input-bar preview and message bubbles.
 * Bitmaps are downsampled at decode time (never full camera resolution in
 * memory) so a 12 MP shot can't OOM the chat list.
 */
object ChatImageFiles {

    /** Decodes [path] capped at [maxSize] px on the long edge. Null when unreadable. */
    private val recent = LruCache<String, Bitmap>(6)

    /** Already drawn a moment ago, so scrolling back to it needs no wait. */
    fun recent(source: String, maxSize: Int): Bitmap? = recent["$maxSize $source"]

    /** The same for a saved photo and one just picked, away from the screen's own thread. */
    suspend fun load(context: Context, source: String, maxSize: Int): Bitmap? = withContext(Dispatchers.IO) {
        recent(source, maxSize) ?: (if (source.startsWith("/")) decodeFile(source, maxSize) else decodePicked(context, source, maxSize))
            ?.also { recent.put("$maxSize $source", it) }
    }

    private fun decodePicked(context: Context, uri: String, maxSize: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri.toUri())) { decoder, info, _ ->
            var sample = 1
            while (maxOf(info.size.width, info.size.height) / sample > maxSize) sample *= 2
            decoder.setTargetSampleSize(sample)
        }
    } catch (_: Exception) {
        null
    }

    fun decodeFile(path: String, maxSize: Int): Bitmap? {
        return try {
            if (!File(path).exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSize) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Throwable) {
            null
        }
    }
}

/** Rounded photo shown at the top of a user bubble. Silent when unreadable. */
@Composable
fun AttachedPhoto(
    path: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    // Keeps the picked photo while its saved copy loads, so the bubble does not blink.
    val photo by produceState(ChatImageFiles.recent(path, 1024), path) {
        value = ChatImageFiles.load(context, path, 1024) ?: value
        loading = false
    }
    val bitmap = photo
    if (bitmap == null && loading) {
        Box(modifier.fillMaxWidth().height(240.dp))
    } else if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.chat_photo_to_send_content_description),
            modifier = modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
    }
}
