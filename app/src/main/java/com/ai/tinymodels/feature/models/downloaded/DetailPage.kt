package com.ai.tinymodels.feature.models.downloaded

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.feature.models.screens.DownloadedSection
import java.util.Locale
import kotlin.math.roundToInt

/** The pieces of every model page. The low AD comes first; HEAD is who it is and the buttons. */
internal enum class DetailPart { AD, HEAD, FIT, USE, INFO, SOURCE }

internal fun detailColumns(wide: Boolean): List<List<DetailPart>> =
    if (wide) listOf(listOf(DetailPart.HEAD, DetailPart.FIT), listOf(DetailPart.AD, DetailPart.USE, DetailPart.INFO, DetailPart.SOURCE))
    else listOf(DetailPart.entries)

/** One column on a phone, two on a tablet, on a phone held sideways and beside the list. */
@Composable
internal fun DetailPage(part: @Composable (DetailPart) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val columns = detailColumns(maxWidth >= 640.dp)
        Row(
            Modifier.widthIn(max = if (columns.size == 1) 720.dp else 1100.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            columns.forEach { parts ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { parts.forEach { part(it) } }
            }
        }
    }
}

internal fun tokensPerSecond(speed: Float): String =
    if (speed >= 100) speed.roundToInt().toString() else String.format(Locale.getDefault(), "%.1f", speed)

/** "48 s", "3 min 40 s". */
@Composable
internal fun duration(seconds: Int): String {
    val minutes = seconds / 60
    return if (minutes == 0) "$seconds s" else "$minutes min" + if (seconds % 60 == 0) "" else " ${seconds % 60} s"
}

/** How often, how fast and when, from this phone only. */
@Composable
internal fun UseCard(use: ModelUse, pictures: Boolean, extra: (@Composable () -> Unit)? = null) {
    DownloadedSection(stringResource(R.string.library_your_use)) {
        Column(Modifier.padding(top = 6.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val unknown = stringResource(R.string.library_not_measured)
                UseTile(if (pictures) Icons.Outlined.Image else Icons.Outlined.ChatBubbleOutline, "${use.count}", stringResource(if (pictures) R.string.library_use_pictures else R.string.library_use_chats), Modifier.weight(1f))
                if (pictures) UseTile(Icons.Outlined.Bolt, use.speed?.let { duration((1 / it).roundToInt()) } ?: unknown, stringResource(R.string.library_use_time), Modifier.weight(1f))
                else UseTile(Icons.Outlined.Bolt, use.speed?.let { "≈ " + tokensPerSecond(it) } ?: unknown, stringResource(R.string.library_use_speed), Modifier.weight(1f))
                UseTile(Icons.Outlined.Schedule, use.lastUsedAt?.let { Formatters.formatRelativeTime(it, LocalResources.current) } ?: stringResource(R.string.library_never), stringResource(R.string.library_use_last), Modifier.weight(1f))
            }
            extra?.invoke()
        }
    }
}

@Composable
private fun UseTile(icon: ImageVector, value: String, label: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxHeight().background(colors.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(horizontal = 6.dp, vertical = 10.dp).clearAndSetSemantics { contentDescription = "$label: $value" },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = colors.primary)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Asks before a model is deleted, and says what that means. */
@Composable
internal fun DeleteModelDialog(name: String, text: String, onDismiss: () -> Unit, onDelete: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Tiny(TinyMood.WORRIED, Modifier.size(96.dp)) },
    title = { Text(stringResource(R.string.image_downloads_remove, name), textAlign = TextAlign.Center) },
    text = { Text(text) },
    confirmButton = {
        Button(onDelete, colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)) { Text(stringResource(R.string.common_delete)) }
    },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.common_cancel)) } }
)

/** A model that is in use cannot go; [reason] says what to stop first. */
@Composable
internal fun CannotDeleteDialog(reason: String, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Tiny(TinyMood.CONFUSED, Modifier.size(96.dp)) },
    title = { Text(stringResource(R.string.library_cannot_delete), textAlign = TextAlign.Center) },
    text = { Text(reason) },
    confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.common_ok)) } }
)
