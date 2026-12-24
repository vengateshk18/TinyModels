package com.ai.tinymodels.feature.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.FontNativeAd
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.core.ui.theme.fontFamilyFor
import com.ai.tinymodels.domain.model.FontChoice
import com.ai.tinymodels.domain.model.ThemeMode
import java.text.NumberFormat

@Composable
internal fun FontDetailScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    FontContent(
        choice = settings.fontChoice,
        scale = settings.fontScale,
        onBack = onBack,
        onChoice = { viewModel.setFontChoice(it) },
        onScale = { viewModel.setFontScale(it) },
        ad = { FontNativeAd() }
    )
}

@Composable
private fun FontContent(
    choice: FontChoice,
    scale: Float,
    onBack: () -> Unit,
    onChoice: (FontChoice) -> Unit,
    onScale: (Float) -> Unit,
    ad: @Composable () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.surfaceContainerLow,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        topBar = {
            SettingsDetailTopBar(title = stringResource(R.string.settings_font), onBack = onBack)
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            BoxWithConstraints(
                Modifier.widthIn(max = 1000.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 16.dp)
            ) {
                val textScale = LocalDensity.current.fontScale * scale
                val wide = maxWidth >= 600.dp && maxWidth >= 460.dp * textScale
                Column(
                    Modifier.align(Alignment.TopCenter).widthIn(max = if (wide) 1000.dp else 540.dp)
                        .fillMaxWidth()
                ) {
                    if (wide) {
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Column(Modifier.weight(1f)) { FontSizePanel(choice, scale, onScale) }
                            FontFamilies(choice, onChoice, textScale, Modifier.weight(1f))
                        }
                    } else {
                        FontSizePanel(choice, scale, onScale)
                        FontFamilies(choice, onChoice, textScale, Modifier.padding(top = 18.dp))
                    }
                    // Keep the ad below the entire editor in both layouts, never between controls.
                    ad()
                }
            }
        }
    }
}

@Composable
private fun FontSizePanel(choice: FontChoice, scale: Float, onScale: (Float) -> Unit) {
    val saved = FontSizeDraft.fromScale(scale)
    // An earlier DataStore acknowledgement must not roll back a second tap or a drag.
    var local by remember { mutableStateOf<FontSizeDraft?>(null) }
    LaunchedEffect(saved) { if (local == saved) local = null }
    fun current() = local ?: saved
    fun submit(next: FontSizeDraft) { local = next.finish(onScale) }

    val draft = current()
    val locale = LocalConfiguration.current.locales[0]
    val percent = remember(locale, draft.percent) {
        NumberFormat.getPercentInstance(locale).format(draft.scale.toDouble())
    }
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.settings_font_size)
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 14.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    label, modifier = Modifier.padding(end = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(percent, style = MaterialTheme.typography.titleMedium, color = colors.primary,
                        fontWeight = FontWeight.Bold)
                    IconButton(onClick = { submit(current().reset()) }, enabled = draft.percent != FontSizeDraft.DEFAULT) {
                        Icon(Icons.Filled.RestartAlt, stringResource(R.string.settings_font_reset))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(
                    onClick = { submit(current().smaller()) },
                    enabled = draft.percent > FontSizeDraft.MIN,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Remove, stringResource(R.string.settings_font_smaller))
                }
                Slider(
                    value = draft.percent.toFloat(),
                    onValueChange = { local = current().preview(it) },
                    valueRange = FontSizeDraft.MIN.toFloat()..FontSizeDraft.MAX.toFloat(),
                    steps = FontSizeDraft.INNER_STOPS,
                    onValueChangeFinished = { submit(current()) },
                    modifier = Modifier.weight(1f).semantics {
                        contentDescription = label
                        stateDescription = percent
                    }
                )
                FilledTonalIconButton(
                    onClick = { submit(current().larger()) },
                    enabled = draft.percent < FontSizeDraft.MAX,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Add, stringResource(R.string.settings_font_larger))
                }
            }
            FontSpecimen(choice, draft.scale)
        }
    }
}

@Composable
private fun specimenFamily(choice: FontChoice): FontFamily {
    // Layoutlib cannot query Play Services. At runtime Compose uses the system face
    // while a downloadable font is loading or if its provider is unavailable.
    if (LocalInspectionMode.current) return FontFamily.Default
    return remember(choice) { fontFamilyFor(choice) }
}

@Composable
private fun FontSpecimen(choice: FontChoice, scale: Float) {
    val family = specimenFamily(choice)
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        shape = RoundedCornerShape(15.dp, 15.dp, 15.dp, 4.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer
    ) {
        // Sizes are absolute sp values so the already applied app scale isn't multiplied twice.
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                stringResource(R.string.app_name), fontFamily = family,
                fontSize = (22 * scale).sp, lineHeight = (29 * scale).sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(R.string.settings_font_preview_body), fontFamily = family,
                fontSize = (16 * scale).sp, lineHeight = (24 * scale).sp
            )
            Text(
                stringResource(R.string.settings_font_preview_small), fontFamily = family,
                fontSize = (12 * scale).sp, lineHeight = (18 * scale).sp
            )
        }
    }
}

@Composable
private fun FontFamilies(
    selected: FontChoice,
    onChoice: (FontChoice) -> Unit,
    textScale: Float,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.settings_font_sheet_title),
            modifier = Modifier.padding(start = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
            val columns = if (maxWidth >= 264.dp * textScale.coerceAtLeast(1f)) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FontChoice.entries.chunked(columns).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { choice ->
                            FontTile(
                                choice = choice,
                                selected = choice == selected,
                                onSelect = { if (choice != selected) onChoice(choice) },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }
        Text(
            stringResource(R.string.settings_font_download_hint),
            modifier = Modifier.padding(horizontal = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
    }
}

@Composable
private fun FontTile(choice: FontChoice, selected: Boolean, onSelect: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val fill by animateColorAsState(
        if (selected) colors.secondaryContainer else colors.surfaceContainerLowest,
        label = "Font selection"
    )
    Surface(
        modifier = modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        shape = shape,
        color = fill,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
        border = if (selected) BorderStroke(1.dp, colors.secondary) else null
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                stringResource(R.string.settings_font_specimen),
                modifier = Modifier.clearAndSetSemantics { },
                fontFamily = specimenFamily(choice),
                fontSize = 20.sp, lineHeight = 25.sp
            )
            Text(
                stringResource(choice.labelRes),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.secondary
                )
            }
        }
    }
}

@Preview(name = "Font • light", widthDp = 390, heightDp = 820)
@Composable
private fun FontLightPreview() {
    TinyModelsTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        FontContent(FontChoice.SYSTEM, 1f, {}, {}, {})
    }
}

@Preview(name = "Font • landscape", widthDp = 680, heightDp = 370)
@Composable
private fun FontLandscapePreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false, fontScale = 1.15f) {
        FontContent(FontChoice.INTER, 1.15f, {}, {}, {})
    }
}

@Preview(name = "Font • large text", widthDp = 320, heightDp = 850, fontScale = 2f, locale = "de")
@Composable
private fun FontLargeTextPreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false, fontScale = 1.3f) {
        FontContent(FontChoice.SYSTEM, 1.3f, {}, {}, {})
    }
}
