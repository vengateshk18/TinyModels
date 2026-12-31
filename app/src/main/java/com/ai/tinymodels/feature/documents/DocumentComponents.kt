package com.ai.tinymodels.feature.documents

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.addons.AddOnWait
import com.ai.tinymodels.data.documents.LibraryDocument
import com.ai.tinymodels.domain.documents.DocumentFormat

private val DocumentFormat.icon: ImageVector
    get() = when (this) {
        DocumentFormat.PDF -> Icons.Filled.PictureAsPdf
        DocumentFormat.WORD, DocumentFormat.OPEN_TEXT, DocumentFormat.RTF -> Icons.Filled.Description
        DocumentFormat.EXCEL, DocumentFormat.OPEN_SHEET, DocumentFormat.CSV -> Icons.Filled.TableChart
        DocumentFormat.POWERPOINT, DocumentFormat.OPEN_SLIDES -> Icons.Filled.Slideshow
        DocumentFormat.EPUB -> Icons.AutoMirrored.Filled.MenuBook
        DocumentFormat.HTML -> Icons.Filled.Language
        DocumentFormat.MARKDOWN -> Icons.AutoMirrored.Filled.Article
        DocumentFormat.TEXT -> Icons.Filled.Code
    }

/** The colours people already know these files by. */
private val DocumentFormat.tint: Color
    get() = when (this) {
        DocumentFormat.PDF -> Color(0xFFE5533D)
        DocumentFormat.WORD, DocumentFormat.OPEN_TEXT, DocumentFormat.RTF -> Color(0xFF3F7DDB)
        DocumentFormat.EXCEL, DocumentFormat.OPEN_SHEET, DocumentFormat.CSV -> Color(0xFF2E9E64)
        DocumentFormat.POWERPOINT, DocumentFormat.OPEN_SLIDES -> Color(0xFFE08A2B)
        DocumentFormat.EPUB -> Color(0xFF8E5BD0)
        DocumentFormat.HTML, DocumentFormat.MARKDOWN, DocumentFormat.TEXT -> Color(0xFF5E7A8C)
    }

@Composable
internal fun DocumentBadge(format: DocumentFormat, size: Dp = 44.dp) {
    Box(Modifier.size(size).background(format.tint.copy(alpha = .16f), RoundedCornerShape(size * .3f)),
        contentAlignment = Alignment.Center) {
        Icon(format.icon, null, Modifier.size(size * .55f), tint = format.tint)
    }
}

/** A document with its size and how it can be searched. [trailing] holds the row's actions. */
@Composable
internal fun DocumentRow(
    document: LibraryDocument,
    modifier: Modifier = Modifier,
    learning: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val content: @Composable () -> Unit = {
        Column(Modifier.animateContentSize()) {
            Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                DocumentBadge(document.format)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(document.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(
                            Formatters.formatBytes(document.bytes, resources),
                            when {
                                document.fullyUnderstood -> stringResource(R.string.documents_smart_ready)
                                learning -> stringResource(R.string.documents_smart_preparing, document.understood, document.passages)
                                else -> stringResource(R.string.documents_smart_keywords)
                            }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                    )
                }
                trailing()
            }
            AnimatedVisibility(learning && !document.fullyUnderstood) {
                val done by animateFloatAsState(document.understood.toFloat() / document.passages.coerceAtLeast(1), label = "Learning")
                LinearProgressIndicator({ done }, Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 10.dp))
            }
        }
    }
    val shape = RoundedCornerShape(20.dp)
    val card = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    if (onClick == null) Card(modifier.fillMaxWidth(), shape = shape, colors = card) { content() }
    else Card(onClick, modifier.fillMaxWidth(), shape = shape, colors = card) { content() }
}

/** Explains and controls the optional search model. Gone once it is ready: nothing is left to decide. */
@Composable
internal fun SearchModelCard(state: AddOnState, onDownload: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier, onDiscard: (() -> Unit)? = null) {
    AnimatedVisibility(state != AddOnState.Ready, modifier) {
        val colors = MaterialTheme.colorScheme
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer)) {
            Column(Modifier.padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(24.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.documents_smart_title), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.documents_smart_body,
                            Formatters.formatBytes(AddOn.DOCUMENT_SEARCH.bytes, LocalResources.current)),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                AddOnControls(state, onDownload, onCancel, onDiscard)
            }
        }
    }
}

/** Download button, progress with cancel, or what went wrong. Shared by every optional download. */
@Composable
internal fun AddOnControls(
    state: AddOnState, onDownload: () -> Unit, onCancel: () -> Unit, onDiscard: (() -> Unit)? = null
) {
    var confirm by remember { mutableStateOf(false) }
    val (bytes, total) = when (state) {
        is AddOnState.Downloading -> state.bytes to state.total
        is AddOnState.Paused -> state.bytes to state.total
        else -> 0L to 0L
    }
    fun discard() {
        if (total > 0 && bytes > total / 10) confirm = true else onDiscard?.invoke()
    }
    if (confirm && state != AddOnState.Ready) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.voice_addon_discard)) },
        text = { Text(stringResource(R.string.voice_addon_discard_body)) },
        confirmButton = { TextButton({ confirm = false; onDiscard?.invoke() }) { Text(stringResource(R.string.downloads_cancel_confirm)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.downloads_cancel_keep)) } }
    )
    when (state) {
        is AddOnState.Downloading, is AddOnState.Paused -> {
            val progress = (state as? AddOnState.Downloading)?.progress
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (state is AddOnState.Downloading) {
                    if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
                }
                if (state is AddOnState.Downloading && progress == null) {
                    val waiting = when (state.waiting) {
                        AddOnWait.WIFI -> R.string.voice_addon_wait_wifi
                        AddOnWait.QUEUED -> R.string.voice_addon_queued
                        else -> R.string.documents_smart_waiting
                    }
                    Text(stringResource(waiting), style = MaterialTheme.typography.labelMedium)
                }
                if (total > 0) Text(stringResource(R.string.voice_addon_progress,
                    Formatters.formatBytes(bytes, LocalResources.current), Formatters.formatBytes(total, LocalResources.current)),
                    style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state is AddOnState.Paused) {
                        Button(onDownload) { Text(stringResource(R.string.voice_addon_resume)) }
                    } else {
                        TextButton(onCancel) { Text(stringResource(R.string.voice_addon_pause)) }
                    }
                    if (onDiscard != null) TextButton(::discard) { Text(stringResource(R.string.common_cancel)) }
                }
            }
        }
        AddOnState.Ready -> Unit
        else -> {
            if (state is AddOnState.Failed) Text(
                stringResource(if (state.noSpace) R.string.documents_smart_no_space else R.string.documents_smart_failed),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
            )
            Button(onDownload, Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                Text(stringResource(if (state is AddOnState.Failed) R.string.common_retry else R.string.home_step_download_title),
                    Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Files that go with the next prompt. Each one can be taken out again. */
@Composable
internal fun ComposerDocuments(documents: List<LibraryDocument>, reading: Boolean, onRemove: (String) -> Unit) {
    if (documents.isEmpty() && !reading) return
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        documents.forEach { document -> FileCard(document) { onRemove(document.id) } }
        if (reading) Row(Modifier.heightIn(min = 36.dp).padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.documents_reading), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
    }
}

/** A file as it looks in a prompt, before and after sending. */
@Composable
internal fun FileCard(document: LibraryDocument, modifier: Modifier = Modifier, onRemove: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = colors.surfaceContainerHighest, contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .5f))) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 8.dp, end = if (onRemove == null) 12.dp else 0.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DocumentBadge(document.format, 32.dp)
            // No weight: these cards also stand in rows that scroll, where it would leave no room for the name.
            Text(document.name, Modifier.widthIn(max = 180.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis)
            if (onRemove != null) IconButton(onRemove) {
                Icon(Icons.Filled.Close, stringResource(R.string.documents_remove, document.name), Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}

/** A sheet of paper being read: a soft light runs over its lines. Decorative. */
@Composable
internal fun ReadingPages(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val motion = rememberInfiniteTransition(label = "Reading pages")
    val light by motion.animateFloat(-.2f, 1.2f, infiniteRepeatable(tween(2_400, easing = LinearEasing)), label = "Light")
    val float by motion.animateFloat(-1f, 1f, infiniteRepeatable(tween(2_800), RepeatMode.Reverse), label = "Float")
    Canvas(modifier) {
        val page = Size(size.width * .56f, size.height * .74f)
        fun sheet(offset: Offset, color: Color) = drawRoundRect(color, offset, page, CornerRadius(page.width * .12f))
        val lift = float * size.height * .02f
        sheet(Offset(size.width * .08f, size.height * .18f - lift), colors.tertiaryContainer)
        sheet(Offset(size.width * .36f, size.height * .08f + lift), colors.primaryContainer)
        val front = Offset(size.width * .22f, size.height * .13f + lift * .4f)
        sheet(front, colors.surfaceContainerHighest)
        val lines = 6
        repeat(lines) { index ->
            val y = front.y + page.height * (.16f + index * .13f)
            val glow = (1f - kotlin.math.abs(light - index / (lines - 1f)) * 3f).coerceIn(0f, 1f)
            val width = page.width * if (index == lines - 1) .42f else .72f
            drawLine(colors.outlineVariant, Offset(front.x + page.width * .14f, y), Offset(front.x + page.width * .14f + width, y),
                strokeWidth = page.height * .045f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            if (glow > 0f) drawLine(colors.primary.copy(alpha = glow), Offset(front.x + page.width * .14f, y),
                Offset(front.x + page.width * .14f + width, y), strokeWidth = page.height * .045f,
                cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
