package com.ai.tinymodels.feature.devnotes

import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.TopAd
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.feature.web.LocalLinkOpener
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What every update brought. Phones get a list that opens; wide screens show the versions beside the notes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevNotesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val notes by produceState(emptyList<DevNote>()) {
        value = withContext(Dispatchers.IO) {
            parseDevNotes(context.assets.open(DEV_NOTES_FILE).bufferedReader().use { it.readText() }).shownIn(BuildConfig.DEBUG)
        }
    }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.devnotes_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
    ) { padding ->
        val first = notes.firstOrNull() ?: return@Scaffold
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            // Shared by both layouts, so turning the phone keeps the same version open.
            var open by rememberSaveable { mutableStateOf<String?>(first.version) }
            if (maxWidth >= 700.dp) Row(Modifier.fillMaxSize()) {
                val shown = notes.firstOrNull { it.version == open } ?: first
                LazyColumn(Modifier.width(288.dp).fillMaxHeight(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(notes, key = { it.version }) { note -> VersionRow(note, note == shown) { open = note.version } }
                }
                // A new version starts at its top.
                val scroll = rememberSaveable(shown.version, saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(start = 8.dp, end = 24.dp, top = 16.dp, bottom = 24.dp)) {
                    Column(Modifier.widthIn(max = 720.dp), Arrangement.spacedBy(16.dp)) {
                        TopAd(AdPlacement.DevNotes)
                        Greeting()
                        VersionTitle(note = shown)
                        NoteBody(shown)
                        NativeAdSlot(AdPlacement.DevNotes, verticalSpacing = 0.dp)
                    }
                }
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "greeting") {
                    Column {
                        TopAd(AdPlacement.DevNotes, gap = 12.dp)
                        Greeting()
                    }
                }
                items(notes, key = { it.version }) { note ->
                    NoteCard(note, open == note.version) { open = if (open == note.version) null else note.version }
                }
                item(key = "ad") { NativeAdSlot(AdPlacement.DevNotes, verticalSpacing = 0.dp) }
            }
        }
    }
}

@Composable
private fun Greeting() {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Tiny(TinyMood.WAVING, Modifier.size(76.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.devnotes_subtitle), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.devnotes_installed, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
                if (LocalConfiguration.current.locales[0].language != "en") {
                    Text(stringResource(R.string.devnotes_english), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun NoteCard(note: DevNote, expanded: Boolean, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "note")
    val state = stringResource(if (expanded) R.string.thinking_expanded else R.string.thinking_collapsed)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = state }.padding(16.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                VersionTitle(note, Modifier.weight(1f))
                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.rotate(turn), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(expanded) { NoteBody(note, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) }
        }
    }
}

@Composable
private fun VersionRow(note: DevNote, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (selected) colors.secondaryContainer else colors.surface, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).selectable(selected, role = Role.Tab, onClick = onClick),
    ) { VersionTitle(note, Modifier.padding(14.dp)) }
}

@Composable
private fun VersionTitle(note: DevNote, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val date = remember(note.date, locale) { note.date?.let { LocalDate.parse(it).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)) } }
    Column(modifier, Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(
                if (note.released) note.version else stringResource(R.string.devnotes_next), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.primary,
            )
            if (note.version == BuildConfig.VERSION_NAME) Surface(color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer, shape = CircleShape) {
                Text(stringResource(R.string.devnotes_current), Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        Text(note.title, style = MaterialTheme.typography.titleSmall)
        if (date != null) Text(date, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun NoteBody(note: DevNote, modifier: Modifier = Modifier) {
    val links = LocalLinkOpener.current
    Column(modifier, Arrangement.spacedBy(18.dp)) {
        NoteGroup(Icons.Filled.AutoAwesome, stringResource(R.string.devnotes_new), note.added)
        if (note.improved.isNotEmpty()) NoteGroup(Icons.Filled.Build, stringResource(R.string.devnotes_better), note.improved)
        note.url?.let { url ->
            TextButton(onClick = { links.open(url) }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp))
                Text(stringResource(R.string.devnotes_github), Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun NoteGroup(icon: ImageVector, title: String, items: List<DevNoteItem>) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = colors.primary)
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.primary)
        }
        items.forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(Modifier.padding(top = 7.dp).size(6.dp), CircleShape, colors.primary) {}
                Text(
                    buildAnnotatedString {
                        if (item.name != null) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.onSurface)) { append(item.name + "\n") }
                        append(item.text)
                    },
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
            }
        }
    }
}
