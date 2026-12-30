package com.ai.tinymodels.feature.models.downloaded

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.ImageModelRecommender
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.PublisherLogo
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.usecase.model.DownloadEta
import com.ai.tinymodels.feature.chat.components.ChatImageFiles
import com.ai.tinymodels.feature.imagegen.StudioModelGlyph
import com.ai.tinymodels.feature.imagegen.speedLabel
import com.ai.tinymodels.feature.models.screens.ramGbLabel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class Tone { PRIMARY, SECONDARY, TERTIARY, PLAIN }

@Composable
internal fun Tone.colors(): Pair<Color, Color> = with(MaterialTheme.colorScheme) {
    when (this@colors) {
        Tone.PRIMARY -> primaryContainer to onPrimaryContainer
        Tone.SECONDARY -> secondaryContainer to onSecondaryContainer
        Tone.TERTIARY -> tertiaryContainer to onTertiaryContainer
        Tone.PLAIN -> surfaceContainerHigh to onSurfaceVariant
    }
}

/** What a model can do, or what it is doing. */
@Composable
internal fun LibraryTag(icon: ImageVector, text: String, tone: Tone) {
    val (fill, ink) = tone.colors()
    Row(
        Modifier.background(fill, RoundedCornerShape(8.dp)).padding(start = 7.dp, end = 9.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = ink)
        Text(text, color = ink, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A few facts side by side, each a value over its name. */
@Composable
internal fun FactStrip(facts: List<Pair<String, String>>) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(colors.surfaceContainerLow, RoundedCornerShape(14.dp)).padding(vertical = 9.dp)) {
        facts.forEachIndexed { index, (value, label) ->
            if (index > 0) VerticalDivider(Modifier.fillMaxHeight(), color = colors.outlineVariant)
            Column(
                Modifier.weight(1f).padding(horizontal = 3.dp).clearAndSetSemantics { contentDescription = "$label: $value" },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(value, autoSize = TextAutoSize.StepBased(9.sp, MaterialTheme.typography.labelLarge.fontSize, .5.sp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Text(label, autoSize = TextAutoSize.StepBased(8.sp, MaterialTheme.typography.labelSmall.fontSize, .5.sp), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun LibraryCard(onClick: (() -> Unit)?, modifier: Modifier, selected: Boolean = false, failed: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) colors.primaryContainer.copy(alpha = .35f) else colors.surfaceContainerLowest, label = "library card")
    val border = BorderStroke(if (selected) 2.dp else 1.dp, when { selected -> colors.primary; failed -> colors.error; else -> colors.outlineVariant })
    val shape = RoundedCornerShape(22.dp)
    val body: @Composable () -> Unit = { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(11.dp), content = content) }
    if (onClick == null) Surface(modifier.fillMaxWidth(), shape, fill, border = border, content = body)
    else Surface(onClick, modifier.fillMaxWidth(), shape = shape, color = fill, border = border, content = body)
}

@Composable
private fun NameRow(name: String, line: String, leading: @Composable () -> Unit, trailing: @Composable () -> Unit = { Arrow() }) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
private fun Arrow() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)

/** Files from this phone have no maker, so they get a file instead of a logo. */
@Composable
internal fun TextModelLogo(maker: String?, name: String, size: Dp) {
    if (maker != null) PublisherLogo(maker, name, size = size, shape = RoundedCornerShape(size * .3f))
    else GlyphTile(Icons.AutoMirrored.Filled.InsertDriveFile, Tone.PLAIN, size)
}

@Composable
internal fun GlyphTile(icon: ImageVector, tone: Tone, size: Dp = 48.dp) {
    val (fill, ink) = tone.colors()
    Box(Modifier.size(size).background(fill, RoundedCornerShape(size * .3f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size * .5f), tint = ink)
    }
}

/** The newest picture made with the model says more about it than a symbol. */
@Composable
internal fun PictureCover(manifest: ImageModelManifest, cover: File?, size: Dp) {
    val picture by produceState<Bitmap?>(null, cover) {
        value = cover?.let { withContext(Dispatchers.IO) { runCatching { ChatImageFiles.decodeFile(it.path, 192) }.getOrNull() } }
    }
    picture?.let {
        Image(it.asImageBitmap(), null, Modifier.size(size).clip(RoundedCornerShape(size * .3f)), contentScale = ContentScale.Crop)
    } ?: StudioModelGlyph(manifest, size = size)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

@Composable
internal fun TextModelTags(model: TextModel) {
    val reader = model.file.fileName.isVisionProjectorFile()
    when (model.state) {
        TextModelState.SERVING -> LibraryTag(Icons.Outlined.Dns, stringResource(R.string.library_serving), Tone.SECONDARY)
        TextModelState.IN_MEMORY -> LibraryTag(Icons.Outlined.Memory, stringResource(R.string.library_in_memory), Tone.SECONDARY)
        TextModelState.IDLE -> Unit
    }
    if (reader) LibraryTag(Icons.Outlined.Visibility, stringResource(R.string.library_photo_reader), Tone.PRIMARY)
    else LibraryTag(Icons.Outlined.ChatBubbleOutline, stringResource(R.string.models_segment_chat), Tone.PRIMARY)
    if (model.photos == PhotoReader.READY) LibraryTag(Icons.Outlined.Visibility, stringResource(R.string.server_ability_photos), Tone.PRIMARY)
    if (model.thinking) LibraryTag(Icons.Outlined.Lightbulb, stringResource(R.string.server_ability_thinking), Tone.PRIMARY)
    if (model.file.isImported) LibraryTag(Icons.Outlined.Folder, stringResource(R.string.downloaded_models_imported_badge), Tone.PLAIN)
}

@Composable
internal fun TextModelCard(model: TextModel, selected: Boolean, onClick: () -> Unit, onGetReader: () -> Unit, modifier: Modifier = Modifier) {
    val unknown = stringResource(R.string.downloaded_detail_unknown_value)
    LibraryCard(onClick, modifier, selected) {
        val from = model.maker ?: stringResource(R.string.downloaded_detail_source_device)
        NameRow(model.name, "$from · ${model.file.format.displayName}", { TextModelLogo(model.maker, model.name, 48.dp) })
        Tags { TextModelTags(model) }
        FactStrip(listOf(
            shortSize(Formatters.formatBytes(model.bytes, LocalResources.current)) to stringResource(R.string.library_fact_size),
            (model.parameters ?: unknown) to stringResource(R.string.downloaded_detail_parameters),
            (model.quantization ?: unknown) to stringResource(R.string.downloaded_detail_quantization),
            (model.context ?: unknown) to stringResource(R.string.library_fact_context),
        ))
        if (model.photos == PhotoReader.MISSING) Note(stringResource(R.string.library_photo_reader_missing), onGetReader)
        if (model.file.fileName.isVisionProjectorFile()) Note(stringResource(R.string.library_photo_reader_alone), null)
    }
}

@Composable
private fun Note(text: String, onClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val body: @Composable () -> Unit = {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Visibility, null, Modifier.size(18.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
    }
    val shape = RoundedCornerShape(12.dp)
    if (onClick == null) Surface(shape = shape, color = colors.errorContainer, contentColor = colors.onErrorContainer, content = body)
    else Surface(onClick, shape = shape, color = colors.errorContainer, contentColor = colors.onErrorContainer, content = body)
}

@Composable
internal fun PictureModelCard(model: PictureModel, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val manifest = model.model.manifest
    LibraryCard(onClick, modifier, selected) {
        NameRow(model.name, model.maker ?: stringResource(R.string.downloaded_detail_source_device), { PictureCover(manifest, model.cover, 56.dp) })
        Tags {
            if (model.working) LibraryTag(Icons.Outlined.Image, stringResource(R.string.library_working), Tone.SECONDARY)
            LibraryTag(Icons.Outlined.Image, stringResource(R.string.server_ability_images), Tone.TERTIARY)
            LibraryTag(Icons.Filled.PlayArrow, stringResource(speedLabel(ImageModelRecommender.speed(manifest))), Tone.TERTIARY)
            if (model.model.isImported) LibraryTag(Icons.Outlined.Folder, stringResource(R.string.downloaded_models_imported_badge), Tone.PLAIN)
        }
        FactStrip(listOf(
            shortSize(Formatters.formatBytes(model.bytes, LocalResources.current)) to stringResource(R.string.library_fact_size),
            (if (manifest.minSteps == manifest.maxSteps) "${manifest.minSteps}" else "${manifest.minSteps}–${manifest.maxSteps}") to stringResource(R.string.models_image_settings_steps),
            "${manifest.defaultWidth}×${manifest.defaultHeight}" to stringResource(R.string.library_fact_picture),
            ramGbLabel(manifest.minRamMb) to stringResource(R.string.library_fact_ram),
        ))
    }
}

/** The words and the symbol of a helper model. */
internal class EssentialLook(val name: Int, val about: Int, val feature: Int, val without: Int, val icon: ImageVector, val tone: Tone)

internal val Essential.look: EssentialLook
    get() = when (this) {
        Essential.VOICES -> EssentialLook(R.string.voice_natural_title, R.string.library_voices_about, R.string.voice_mode_title, R.string.library_voices_without, Icons.Outlined.GraphicEq, Tone.PRIMARY)
        Essential.SEARCH -> EssentialLook(R.string.server_ability_search, R.string.library_search_about, R.string.documents_title, R.string.library_search_without, Icons.AutoMirrored.Outlined.ManageSearch, Tone.SECONDARY)
        Essential.IMAGE_CHECK -> EssentialLook(R.string.library_image_check, R.string.library_image_check_about, R.string.image_studio_title, R.string.library_image_check_without, Icons.Outlined.VerifiedUser, Tone.TERTIARY)
        Essential.CHESS -> EssentialLook(R.string.library_chess, R.string.library_chess_about, R.string.games_title, R.string.library_chess_without, Icons.Outlined.SportsEsports, Tone.PRIMARY)
    }

@Composable
internal fun EssentialCard(model: EssentialModel, selected: Boolean, onClick: () -> Unit, onDownload: () -> Unit, modifier: Modifier = Modifier) {
    val look = model.which.look
    LibraryCard(onClick, modifier, selected) {
        NameRow(stringResource(look.name), stringResource(look.about), { GlyphTile(look.icon, look.tone) })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                Formatters.formatBytes(model.which.bytes, LocalResources.current) + " · " + stringResource(R.string.library_used_by, stringResource(look.feature)),
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (model.ready) LibraryTag(Icons.Filled.Check, stringResource(R.string.server_ability_ready), Tone.SECONDARY)
            else Button(onDownload) {
                Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.downloads_button), maxLines = 1)
            }
        }
    }
}

/** What an unfinished download is doing, waiting for, or missing. */
@Composable
internal fun Transfer.line(): String {
    val resources = LocalResources.current
    val of = if (total > 0) stringResource(R.string.library_import_progress, Formatters.formatBytes(bytes, resources), Formatters.formatBytes(total, resources))
        else Formatters.formatBytes(bytes, resources)
    return error ?: when (phase) {
        TransferPhase.PREPARING -> stringResource(R.string.library_preparing)
        TransferPhase.CHECKING -> stringResource(R.string.library_checking)
        TransferPhase.PAUSED -> stringResource(R.string.image_downloads_paused) + " · " + of
        TransferPhase.RUNNING -> of
        TransferPhase.WAITING, TransferPhase.FAILED -> stringResource(when (reason) {
            TransferReason.TURN -> R.string.library_wait_turn
            TransferReason.INTERNET -> R.string.library_wait_internet
            TransferReason.WIFI -> R.string.voice_addon_wait_wifi
            TransferReason.SPACE -> R.string.library_failed_space
            TransferReason.DAMAGED -> R.string.library_failed_damaged
            TransferReason.MEMORY -> R.string.library_failed_memory
            TransferReason.CONNECTION -> R.string.library_failed_connection
            null -> R.string.downloads_failed_line
        })
    }
}

@Composable
internal fun TransferCard(transfer: Transfer, onPause: () -> Unit, onResume: () -> Unit, onDrop: () -> Unit, onFreeSpace: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val failed = transfer.phase == TransferPhase.FAILED
    val name = (transfer.source as? TransferSource.Helper)?.let { stringResource(it.which.look.name) } ?: transfer.name
    val tint = if (failed) colors.error else if (transfer.phase == TransferPhase.RUNNING) colors.primary else colors.outline
    LibraryCard(null, modifier, failed = failed) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            when (val source = transfer.source) {
                is TransferSource.Text -> TextModelLogo(source.download.modelId.substringBefore('/', "").ifBlank { null }, transfer.name, 40.dp)
                is TransferSource.Picture -> StudioModelGlyph(source.manifest, size = 40.dp)
                is TransferSource.Helper -> GlyphTile(source.which.look.icon, source.which.look.tone, 40.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(transfer.line(), style = MaterialTheme.typography.bodySmall, color = if (failed) colors.error else colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (transfer.phase != TransferPhase.CHECKING && transfer.phase != TransferPhase.PREPARING) transfer.percent?.let {
                Text(stringResource(R.string.common_percent, it), color = if (transfer.phase == TransferPhase.RUNNING) colors.primary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
            }
        }
        val bar = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
        if (transfer.phase == TransferPhase.CHECKING || transfer.phase == TransferPhase.PREPARING) LinearProgressIndicator(bar, colors.secondary, colors.surfaceContainerHighest)
        else {
            val part by animateFloatAsState((transfer.percent ?: 0) / 100f, tween(400), label = "download")
            LinearProgressIndicator({ part }, bar, tint, colors.surfaceContainerHighest, gapSize = 0.dp, drawStopIndicator = {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    transfer.bytesPerSecond > 0 && transfer.phase == TransferPhase.RUNNING ->
                        listOfNotNull(stringResource(R.string.downloads_speed_only, Formatters.formatBytes(transfer.bytesPerSecond, resources)),
                            DownloadEta.label(transfer.bytes, transfer.total, transfer.bytesPerSecond)).joinToString(" · ")
                    failed && transfer.bytes > 0 -> stringResource(R.string.library_kept, Formatters.formatBytes(transfer.bytes, resources))
                    else -> ""
                },
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
            )
            when {
                transfer.canPause -> Action(Icons.Filled.Pause, stringResource(R.string.notification_pause), false, onPause)
                failed && transfer.reason == TransferReason.SPACE -> Action(Icons.Outlined.FileOpen, stringResource(R.string.library_free_space), true, onFreeSpace)
                failed -> Action(Icons.Filled.Refresh, stringResource(R.string.common_retry), true, onResume)
                transfer.canContinue -> Action(Icons.Filled.PlayArrow, stringResource(R.string.common_resume), false, onResume)
            }
            IconButton(onDrop) { Icon(Icons.Filled.Close, stringResource(R.string.downloads_cancel_content_description)) }
        }
    }
}

@Composable
private fun Action(icon: ImageVector, text: String, strong: Boolean, onClick: () -> Unit) {
    val content: @Composable () -> Unit = {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, maxLines = 1)
    }
    if (strong) Button(onClick) { content() } else FilledTonalButton(onClick) { content() }
}

/** The grey shape of a card, for the moment before the list is there. */
@Composable
internal fun LibraryCardPlaceholder(modifier: Modifier = Modifier) {
    val shade = MaterialTheme.colorScheme.surfaceContainerHigh
    LibraryCard(null, modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(shade, RoundedCornerShape(14.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth(.6f).height(14.dp).background(shade, RoundedCornerShape(7.dp)))
                Box(Modifier.fillMaxWidth(.35f).height(11.dp).background(shade, RoundedCornerShape(6.dp)))
            }
        }
        Box(Modifier.fillMaxWidth().height(50.dp).background(shade, RoundedCornerShape(14.dp)))
    }
}
