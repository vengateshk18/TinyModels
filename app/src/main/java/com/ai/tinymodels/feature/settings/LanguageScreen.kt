package com.ai.tinymodels.feature.settings

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.common.AppLocale
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppLanguage
import com.ai.tinymodels.domain.model.ThemeMode

/** The app's own language. A tap changes it at once, and this page stays open in the new language. */
@Composable
internal fun LanguageScreen(onBack: () -> Unit, viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val stored by viewModel.language.collectAsStateWithLifecycle()
    val selected = remember(stored, context) { AppLocale.currentLanguage(context, stored) }
    LanguageContent(selected, onBack, ad = { NativeAdSlot(AdPlacement.Language, verticalSpacing = 8.dp) }) { language ->
        if (language == selected) return@LanguageContent
        viewModel.setLanguage(language)
        (context as? Activity)?.let { AppLocale.apply(it, language) }
    }
}

@Composable
internal fun LanguageContent(selected: AppLanguage, onBack: () -> Unit, ad: @Composable () -> Unit = {}, onSelect: (AppLanguage) -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        topBar = { SettingsDetailTopBar(stringResource(R.string.settings_language), onBack) }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val columns = lookColumns(maxWidth.value.coerceAtMost(1000f), LocalDensity.current.fontScale, 260f, most = 3)
            Column(
                Modifier.widthIn(max = 1000.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppLanguage.entries.chunked(columns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { LanguageCard(it, it == selected, Modifier.weight(1f)) { onSelect(it) } }
                            repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                }
                ad()
            }
        }
    }
}

@Composable
private fun LanguageCard(language: AppLanguage, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = onClick), shape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLowest,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = if (selected) BorderStroke(2.dp, colors.primary) else null
    ) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 18.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(language.nativeLabelRes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                language.englishLabelRes?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                }
            }
            if (selected) Icon(Icons.Filled.CheckCircle, null, Modifier.size(24.dp), tint = colors.primary)
        }
    }
}

@Preview(widthDp = 390, heightDp = 820)
@Composable
private fun LanguagePreview() = TinyModelsTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) { LanguageContent(AppLanguage.TAMIL, {}) {} }

@Preview(widthDp = 840, heightDp = 390)
@Composable
private fun LanguageWidePreview() = TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false) { LanguageContent(AppLanguage.SYSTEM, {}) {} }
