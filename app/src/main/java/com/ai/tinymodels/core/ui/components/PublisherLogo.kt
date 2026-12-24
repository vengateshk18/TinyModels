package com.ai.tinymodels.core.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.data.publishers.PublisherAvatarRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PublisherLogoEntryPoint {
    fun publisherAvatars(): PublisherAvatarRepository
}

/** Decoded logos shared by every list, so scrolling never decodes the same image twice. */
private object PublisherLogoMemory {
    val images = LruCache<String, ImageBitmap>(64)
}

/**
 * The publisher's real Hugging Face logo ("google", "Qwen", "unsloth"…), faded in over a
 * coloured letter tile that stays when there is no logo or no network. Decorative: the
 * name is always written next to it.
 */
@Composable
fun PublisherLogo(
    publisher: String,
    fallbackLetter: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    shape: Shape = RoundedCornerShape(14.dp),
) {
    val context = LocalContext.current
    val inPreview = LocalInspectionMode.current
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val key = publisher.lowercase()
    val logo by produceState(PublisherLogoMemory.images.get(key), key, pixels) {
        if (value != null || inPreview || publisher.isBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            val repository = EntryPointAccessors.fromApplication(
                context.applicationContext, PublisherLogoEntryPoint::class.java
            ).publisherAvatars()
            repository.avatar(publisher)?.let { bytes -> decode(bytes, pixels) }
        }?.also { PublisherLogoMemory.images.put(key, it) }
    }
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (fallbackLetter.hashCode().absoluteValue % 3) {
        0 -> scheme.primaryContainer to scheme.onPrimaryContainer
        1 -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.tertiaryContainer to scheme.onTertiaryContainer
    }
    Surface(
        color = if (logo != null) scheme.surfaceContainerHighest else container,
        contentColor = content,
        shape = shape,
        modifier = modifier.size(size).clearAndSetSemantics { },
    ) {
        Crossfade(logo, animationSpec = tween(320), label = "publisherLogo") { image ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (image != null) {
                    Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Text(
                        fallbackLetter.take(1).uppercase(),
                        style = if (size < 36.dp) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** Downsampled to the tile size; avatars can be large uploads. */
private fun decode(bytes: ByteArray, targetPx: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
