package com.ai.tinymodels.feature.imagegen

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.data.imagegen.GeneratedImage
import com.ai.tinymodels.feature.chat.components.ChatImageFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private data class DecodedArtwork(val bitmap: Bitmap?)

/** Only decode visible tiles; a missing or unreadable PNG must not hide its recipe or Delete. */
@Composable
internal fun GalleryArtwork(
    image: GeneratedImage,
    modifier: Modifier,
    thumbnail: Boolean = false,
    reveal: Boolean = false,
    onDecoded: ((Boolean) -> Unit)? = null,
) {
    val decoded by produceState<DecodedArtwork?>(null, image.file, thumbnail) {
        value = null
        value = withContext(Dispatchers.IO) {
            DecodedArtwork(ChatImageFiles.decodeFile(image.filePath, if (thumbnail) 384 else 1024))
        }
    }
    androidx.compose.runtime.LaunchedEffect(decoded) {
        onDecoded?.invoke(decoded?.bitmap != null)
    }
    val bitmap = decoded?.bitmap
    val thumbnailPrompt = if (thumbnail) {
        "${stringResource(R.string.image_gallery_prompt)}: ${image.request.prompt}"
    } else null
    val placeholder = if (thumbnailPrompt != null && bitmap == null) {
        val missing = stringResource(R.string.image_gallery_missing)
        Modifier.semantics {
            contentDescription = thumbnailPrompt
            if (decoded != null) stateDescription = missing
        }
    } else Modifier
    Box(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant).then(placeholder),
        contentAlignment = Alignment.Center,
    ) {
        val alpha = animateFloatAsState(if (bitmap != null) 1f else 0f, tween(if (reveal) 520 else 240),
            label = "Reveal verified image")
        if (reveal) {
            val revealComplete by remember(alpha) { derivedStateOf { alpha.value >= 1f } }
            if (!revealComplete && (decoded == null || bitmap != null)) {
                StudioMotionHero(StudioMotionStage.Still, Modifier.fillMaxSize().graphicsLayer {
                    this.alpha = 1f - alpha.value
                })
            }
        }
        if (bitmap != null) {
            val artwork = Modifier.fillMaxSize()
            Image(
                bitmap.asImageBitmap(),
                contentDescription = thumbnailPrompt ?: image.request.prompt.takeIf { reveal },
                modifier = artwork.graphicsLayer { this.alpha = alpha.value },
                contentScale = if (thumbnail) ContentScale.Crop else ContentScale.Fit,
            )
        } else if (decoded != null) {
            if (thumbnail) {
                Icon(Icons.Outlined.BrokenImage, contentDescription = null)
            } else {
                Text(stringResource(R.string.image_gallery_missing), Modifier.padding(16.dp))
            }
        }
    }
}

@Composable
internal fun ImageDetailScreen(
    image: GeneratedImage,
    resolvedModel: com.ai.tinymodels.core.imagegen.ImageModelManifest? = null,
    previewAdActive: Boolean,
    busy: Boolean,
    onRegenerate: () -> Unit,
    onUseInChat: () -> Unit,
    onSetAsBackground: (() -> Unit)?,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
) {
    val request = image.request
    val colors = MaterialTheme.colorScheme
    val present = remember(image.file) { mutableStateOf(false) }
    val model = resolvedModel ?: ImageModelCatalog.find(image.modelId)
    val details: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surface, modifier = Modifier.studioEntrance(1)) {
                SelectionContainer {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        RecipeValue(R.string.image_gallery_prompt, request.prompt)
                        if (request.negativePrompt.isNotBlank()) {
                            RecipeValue(R.string.image_gallery_negative, request.negativePrompt)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (model != null) StudioModelGlyph(model, size = 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.image_gallery_model), color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                                Text(model?.let { studioModelDisplayName(it) } ?: stringResource(R.string.image_studio_model_error),
                                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RecipeTile(R.string.image_gallery_dimensions, "${request.width} × ${request.height}")
                            RecipeTile(R.string.image_gallery_seed, request.seed.toString())
                            RecipeTile(R.string.image_gallery_steps, request.steps.toString())
                            RecipeTile(R.string.image_gallery_guidance, request.guidanceScale.toString())
                            RecipeTile(R.string.image_gallery_sampler, samplerName(request.sampler) + if (request.scheduler == "karras") " Karras" else "")
                            if (request.clipSkip > 0) RecipeTile(R.string.studio_clip, request.clipSkip.toString())
                            image.startStrength?.let { RecipeTile(R.string.studio_recipe_start, "${(it * 100).toInt()}%") }
                        }
                        Text(
                            remember(image.createdAt) {
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                    .format(Date(image.createdAt))
                            },
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Column(Modifier.studioEntrance(2), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRegenerate, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.padding(end = 8.dp).size(18.dp))
                    Text(stringResource(R.string.image_gallery_repeat))
                }
                // Equal halves when the labels fit; each takes the full width when a language needs it.
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 2,
                ) {
                    val half = Modifier.weight(1f).heightIn(min = 48.dp)
                    FilledTonalButton(onClick = onSave, enabled = !busy && present.value, modifier = half) {
                        Icon(Icons.Outlined.Download, null, Modifier.padding(end = 8.dp).size(18.dp))
                        Text(stringResource(R.string.image_result_save))
                    }
                    FilledTonalButton(onClick = onShare, enabled = !busy && present.value, modifier = half) {
                        Icon(Icons.Outlined.Share, null, Modifier.padding(end = 8.dp).size(18.dp))
                        Text(stringResource(R.string.image_gallery_share))
                    }
                    FilledTonalButton(onClick = onUseInChat, enabled = !busy && present.value, modifier = half) {
                        Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.padding(end = 8.dp).size(18.dp))
                        Text(stringResource(R.string.image_gallery_chat))
                    }
                    if (onSetAsBackground != null) {
                        FilledTonalButton(onClick = onSetAsBackground, enabled = !busy && present.value, modifier = half) {
                            Icon(Icons.Outlined.Wallpaper, null, Modifier.padding(end = 8.dp).size(18.dp))
                            Text(stringResource(R.string.image_gallery_wallpaper))
                        }
                    }
                }
                Text(
                    stringResource(R.string.image_gallery_share_note),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (present.value) ImageReportButton(modelId = image.modelId)
                TextButton(onClick = onDelete, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Icon(Icons.Outlined.DeleteOutline, null, Modifier.padding(end = 8.dp), tint = colors.error)
                    Text(stringResource(R.string.common_delete), color = colors.error)
                }
            }
            NativeAdSlot(
                AdPlacement.ImageGalleryPreview,
                eligible = previewAdActive && present.value && !busy,
                verticalSpacing = 32.dp,
            )
        }
    }
    val scroll = rememberScrollState()
    val artwork = Modifier.clip(RoundedCornerShape(28.dp))
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (maxWidth >= 640.dp) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                GalleryArtwork(image, Modifier.weight(1f).fillMaxSize().padding(vertical = 16.dp).then(artwork)) { present.value = it }
                Box(Modifier.weight(1f).verticalScroll(scroll).padding(vertical = 16.dp)) { details() }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scroll).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val ratio = request.width.toFloat() / request.height.coerceAtLeast(1)
                GalleryArtwork(image, Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(.5f, 2f)).then(artwork)) { present.value = it }
                details()
            }
        }
    }
}

@Composable
private fun RecipeValue(label: Int, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(label), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun RecipeTile(label: Int, value: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}
