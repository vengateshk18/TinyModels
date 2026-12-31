package com.ai.tinymodels.feature.discover

import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.semantics.clearAndSetSemantics
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.DiscoverEntry

// Parts that the paper page and the blog page share.

/** Icons on a cover: a see-through plate keeps them readable on any picture. */
@Composable
internal fun GlassButtons(plate: Color, ink: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Surface(modifier, shape = CircleShape, color = plate, contentColor = ink) { Row { content() } }

@Composable
internal fun ReaderButton(icon: ImageVector, label: Int, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, enabled = enabled) { Icon(icon, stringResource(label)) }

/** White clock and battery on dark pages, dark ones on light pages. The app's own choice comes back afterwards. */
@Composable
internal fun StatusBarIcons(light: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, light) {
        val window = view.context.activity()?.window ?: return@DisposableEffect onDispose { }
        val bars = WindowCompat.getInsetsController(window, view)
        var before = bars.isAppearanceLightStatusBars
        bars.isAppearanceLightStatusBars = !light
        // After the phone is turned the app sets its own choice once more, just after this.
        val again = Runnable {
            if (bars.isAppearanceLightStatusBars == light) {
                before = light
                bars.isAppearanceLightStatusBars = !light
            }
        }
        view.post(again)
        onDispose {
            view.removeCallbacks(again)
            bars.isAppearanceLightStatusBars = before
        }
    }
}

private fun Context.activity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
internal fun AskTinyButton(state: AskState, label: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilledTonalButton(
        onClick, modifier.heightIn(min = 48.dp), enabled = !state.working, contentPadding = PaddingValues(horizontal = 14.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            disabledContainerColor = colors.secondaryContainer.copy(alpha = .6f), disabledContentColor = colors.onSecondaryContainer
        )
    ) {
        val progress = state.progress
        when {
            !state.working -> Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(18.dp))
            progress == null -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else -> CircularProgressIndicator({ progress }, Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        ButtonLabel(stringResource(if (state.working) R.string.reader_ask_preparing else label))
    }
}

/** The words on a button beside others. Smaller letters are better than missing ones in long languages. */
@Composable
internal fun ButtonLabel(text: String) = BasicText(
    text, Modifier.padding(start = 8.dp), maxLines = 1,
    style = MaterialTheme.typography.labelLarge.copy(color = LocalContentColor.current, textAlign = TextAlign.Center),
    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = .5.sp)
)

/** Opens the chat once the document is ready, or says why it is not. */
@Composable
internal fun AskTinyResult(state: AskState, snackbar: SnackbarHostState, onChat: (String) -> Unit, onDone: () -> Unit) {
    val open by rememberUpdatedState(onChat)
    LaunchedEffect(state.document) {
        val id = state.document ?: return@LaunchedEffect
        onDone()
        open(id)
    }
    val message = state.error?.let { stringResource(it) }
    LaunchedEffect(state.error) {
        if (message == null) return@LaunchedEffect
        snackbar.showSnackbar(message)
        onDone()
    }
}

@Composable
internal fun ReaderHeading(text: Int, count: Int? = null) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(stringResource(text), Modifier.weight(1f, fill = false).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    if (count != null) Text(java.text.NumberFormat.getIntegerInstance().format(count), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun ReaderRow(icon: ImageVector, plate: Color, ink: Color, title: String, detail: String?, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick, Modifier.fillMaxWidth(), enabled = enabled, shape = RoundedCornerShape(18.dp), color = colors.surfaceContainer, contentColor = colors.onSurface) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp).background(plate, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = ink) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        }
    }
}

/** Other papers or posts. */
@Composable
internal fun MoreToRead(title: Int, entries: List<DiscoverEntry>, onOpen: (String) -> Unit) {
    if (entries.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val locale = LocalResources.current.configuration.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ReaderHeading(title)
        entries.forEach { entry ->
            val detail = listOfNotNull(
                publicationDate(entry.date, locale),
                entry.readingMinutes?.let { pluralStringResource(R.plurals.discover_read_minutes, it, it) },
                entry.upvotes?.let { pluralStringResource(R.plurals.discover_upvotes, it, it) }
            ).joinToString(" · ")
            ReaderRow(Icons.AutoMirrored.Filled.Article, colors.primaryContainer, colors.onPrimaryContainer, entry.title, detail) { onOpen(entry.id) }
        }
    }
}

/** Up to four people as overlapping circles. The names stand beside them, so screen readers skip these. */
@Composable
internal fun PeopleCircles(names: List<String>, rim: Color, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val looks = listOf(
        colors.primary to colors.onPrimary, colors.secondaryContainer to colors.onSecondaryContainer,
        colors.tertiaryContainer to colors.onTertiaryContainer, colors.errorContainer to colors.onErrorContainer
    )
    val shown = names.take(looks.size)
    Box(modifier.padding(end = (26 * (shown.size - 1).coerceAtLeast(0)).dp)) {
        shown.forEachIndexed { index, name ->
            val (plate, ink) = looks[index]
            Surface(Modifier.offset(x = (26 * index).dp).size(34.dp), shape = CircleShape, color = plate, contentColor = ink, border = BorderStroke(2.dp, rim)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(initials(name), Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

internal fun shareLink(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, url)
    runCatching { context.startActivity(Intent.createChooser(send, title)) }
}

@Preview(widthDp = 360)
@Composable
private fun AskTinyButtonPreview() = TinyModelsTheme(ThemeMode.LIGHT, AppTheme.DEFAULT, dynamicColor = false) {
    Column(Modifier.background(MaterialTheme.colorScheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AskTinyButton(AskState(), R.string.reader_ask_about) { }
        AskTinyButton(AskState(working = true, progress = .4f), R.string.reader_ask_about) { }
        PeopleCircles(listOf("Mina Okafor", "Layla Haddad", "Jonas Lindqvist"), MaterialTheme.colorScheme.surface)
    }
}
