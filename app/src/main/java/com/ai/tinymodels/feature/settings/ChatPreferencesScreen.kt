package com.ai.tinymodels.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.SearchProvider
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.domain.model.WebSearchMode
import com.ai.tinymodels.domain.model.webSearchMode

internal val WebSearchMode.titleRes: Int get() = when (this) {
    WebSearchMode.OFF -> R.string.settings_chat_search_off
    WebSearchMode.WHEN_NEEDED -> R.string.settings_chat_search_needed
    WebSearchMode.ALWAYS -> R.string.settings_chat_search_always
}

@Composable
internal fun ChatThinkingScreen(onBack: () -> Unit, viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    ChatThinkingContent(
        settings, onBack,
        onThinkingChange = { viewModel.setThinkingMode(it) },
        onShowThinkingChange = { viewModel.setShowThinking(it) },
        onTokenCountsChange = { viewModel.setShowTokenCounts(it) },
        ad = { NativeAdSlot(AdPlacement.ChatThinkingDisplay, verticalSpacing = 0.dp) }
    )
}

@Composable
private fun ChatThinkingContent(
    settings: AppSettings,
    onBack: () -> Unit,
    onThinkingChange: (ThinkingMode) -> Unit,
    onShowThinkingChange: (Boolean) -> Unit,
    onTokenCountsChange: (Boolean) -> Unit,
    ad: @Composable () -> Unit = {}
) {
    ChatDetailPage(R.string.settings_chat_thinking_display, onBack, footer = ad) {
        SettingsSection(stringResource(R.string.thinking_mode), Icons.Filled.Psychology) {
            SettingsSwitchItem(
                Icons.Filled.Psychology,
                stringResource(R.string.thinking_default_title),
                stringResource(R.string.thinking_default_help),
                settings.thinkingMode == ThinkingMode.THINKING,
                onCheckedChange = {
                    onThinkingChange(if (it) ThinkingMode.THINKING else ThinkingMode.ANSWER_ONLY)
                }
            )
        }
        SettingsSection(stringResource(R.string.settings_chat_display), Icons.Filled.Lightbulb) {
            SettingsSwitchItem(
                Icons.Filled.Lightbulb,
                stringResource(R.string.settings_show_thinking),
                stringResource(R.string.thinking_visibility_help),
                settings.showThinking,
                onCheckedChange = onShowThinkingChange
            )
            SettingsDivider()
            SettingsSwitchItem(
                Icons.Filled.Tag,
                stringResource(R.string.settings_show_token_counts),
                stringResource(R.string.settings_show_token_counts_subtitle),
                settings.showTokenCounts,
                onCheckedChange = onTokenCountsChange
            )
        }
    }
}

@Composable
internal fun ChatSearchScreen(onBack: () -> Unit, viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    ChatSearchContent(
        settings, onBack,
        onModeChange = { viewModel.setWebSearchMode(it) },
        onProviderSave = { provider, key, url, fallback ->
            viewModel.setSearchProvider(provider)
            viewModel.setSearchApiKey(key)
            viewModel.setSearxngUrl(url)
            viewModel.setWebReaderFallback(fallback)
        },
        ad = { NativeAdSlot(AdPlacement.ChatWebSearch, verticalSpacing = 0.dp) }
    )
}

@Composable
private fun ChatSearchContent(
    settings: AppSettings,
    onBack: () -> Unit,
    onModeChange: (WebSearchMode) -> Unit,
    onProviderSave: (SearchProvider, String, String, Boolean) -> Unit,
    ad: @Composable () -> Unit = {}
) {
    var confirmAlways by rememberSaveable { mutableStateOf(false) }
    var showProvider by rememberSaveable { mutableStateOf(false) }
    ChatDetailPage(R.string.settings_web_search, onBack, footer = ad) {
        DetailHint(R.string.settings_web_search_subtitle)
        ChatOptionSelector(
            heading = R.string.settings_chat_search_mode,
            selected = settings.webSearchMode,
            choices = listOf(
                ChatOption(WebSearchMode.OFF, Icons.Rounded.PublicOff,
                    WebSearchMode.OFF.titleRes, R.string.settings_chat_search_off_help),
                ChatOption(WebSearchMode.WHEN_NEEDED, Icons.Rounded.TravelExplore,
                    WebSearchMode.WHEN_NEEDED.titleRes, R.string.settings_chat_search_needed_help),
                ChatOption(WebSearchMode.ALWAYS, Icons.Rounded.Language,
                    WebSearchMode.ALWAYS.titleRes, R.string.settings_chat_search_always_help)
            ),
            onSelect = { mode ->
                if (mode == WebSearchMode.ALWAYS) confirmAlways = true else onModeChange(mode)
            }
        )
        SettingsSection(stringResource(R.string.settings_chat_advanced), Icons.Filled.Search) {
            SettingsNavigationItem(
                Icons.Filled.Search,
                stringResource(R.string.settings_search_provider),
                searchProviderSubtitle(settings),
                onClick = { showProvider = true }
            )
        }
    }
    if (confirmAlways) {
        AlertDialog(
            onDismissRequest = { confirmAlways = false },
            title = { Text(stringResource(R.string.settings_web_search_always_dialog_title)) },
            text = { Text(stringResource(R.string.settings_chat_search_always_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmAlways = false
                    onModeChange(WebSearchMode.ALWAYS)
                }) { Text(stringResource(R.string.settings_web_search_always_enable)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmAlways = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
    if (showProvider) {
        WebSearchSettingsDialog(settings, { showProvider = false }) { provider, key, url, fallback ->
            onProviderSave(provider, key, url, fallback)
            showProvider = false
        }
    }
}

@Composable
internal fun ChatPerformanceScreen(onBack: () -> Unit, viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    ChatPerformanceContent(
        settings, onBack,
        onBackendChange = { viewModel.setDefaultBackend(it) },
        ad = { NativeAdSlot(AdPlacement.ChatModelPerformance, verticalSpacing = 0.dp) }
    )
}

@Composable
private fun ChatPerformanceContent(
    settings: AppSettings,
    onBack: () -> Unit,
    onBackendChange: (BackendPreference) -> Unit,
    ad: @Composable () -> Unit = {}
) {
    ChatDetailPage(R.string.settings_chat_performance, onBack, footer = ad) {
        DetailHint(R.string.settings_chat_backend_help)
        ChatOptionSelector(
            heading = R.string.settings_default_backend,
            selected = settings.defaultBackend,
            choices = listOf(
                ChatOption(BackendPreference.AUTO, Icons.Rounded.AutoAwesome,
                    R.string.settings_backend_auto, R.string.settings_chat_backend_auto_help, recommended = true),
                ChatOption(BackendPreference.GPU, Icons.Rounded.ViewInAr,
                    R.string.settings_backend_gpu, R.string.settings_chat_backend_gpu_help),
                ChatOption(BackendPreference.CPU, Icons.Rounded.Memory,
                    R.string.settings_backend_cpu, R.string.settings_chat_backend_cpu_help)
            ),
            onSelect = onBackendChange
        )
    }
}

@Composable
private fun ChatDetailPage(
    @StringRes title: Int,
    onBack: () -> Unit,
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        topBar = { SettingsDetailTopBar(stringResource(title), onBack) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                content()
                footer()
            }
        }
    }
}

@Composable
private fun DetailHint(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@StringRes
internal fun backendLabel(backend: BackendPreference): Int = when (backend) {
    BackendPreference.AUTO -> R.string.settings_backend_auto
    BackendPreference.GPU -> R.string.settings_backend_gpu
    BackendPreference.CPU -> R.string.settings_backend_cpu
}


@Composable
private fun searchProviderSubtitle(settings: AppSettings): String {
    return when (settings.searchProvider) {
        SearchProvider.KEYLESS -> stringResource(R.string.settings_search_provider_keyless)
        SearchProvider.BRAVE -> if (settings.searchApiKey.isNotBlank()) stringResource(R.string.settings_search_provider_brave) else stringResource(R.string.settings_search_not_configured)
        SearchProvider.TAVILY -> if (settings.searchApiKey.isNotBlank()) stringResource(R.string.settings_search_provider_tavily) else stringResource(R.string.settings_search_not_configured)
        SearchProvider.SEARXNG -> if (settings.searxngUrl.isNotBlank()) stringResource(R.string.settings_search_provider_searxng) else stringResource(R.string.settings_search_not_configured)
    }
}

@Composable
private fun WebSearchSettingsDialog(
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (SearchProvider, String, String, Boolean) -> Unit
) {
    var provider by remember { mutableStateOf(settings.searchProvider) }
    var apiKey by remember { mutableStateOf(settings.searchApiKey) }
    var searxngUrl by remember { mutableStateOf(settings.searxngUrl) }
    var readerFallback by remember { mutableStateOf(settings.webReaderFallback) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_search_provider_dialog_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.selectableGroup()) {
                    ProviderRadioRow(stringResource(R.string.settings_search_provider_keyless), provider == SearchProvider.KEYLESS) { provider = SearchProvider.KEYLESS }
                    ProviderRadioRow(stringResource(R.string.settings_search_provider_brave), provider == SearchProvider.BRAVE) { provider = SearchProvider.BRAVE }
                    ProviderRadioRow(stringResource(R.string.settings_search_provider_tavily), provider == SearchProvider.TAVILY) { provider = SearchProvider.TAVILY }
                    ProviderRadioRow(stringResource(R.string.settings_search_provider_searxng), provider == SearchProvider.SEARXNG) { provider = SearchProvider.SEARXNG }
                }

                Spacer(Modifier.height(12.dp))

                if (provider == SearchProvider.BRAVE || provider == SearchProvider.TAVILY) {
                    OutlinedTextField(
                        value = apiKey,
                        visualTransformation = PasswordVisualTransformation(),
                        onValueChange = { apiKey = it },
                        label = { Text(stringResource(R.string.settings_search_api_key)) },
                        placeholder = { Text(stringResource(R.string.settings_search_api_key_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (provider == SearchProvider.SEARXNG) {
                    OutlinedTextField(
                        value = searxngUrl,
                        onValueChange = { searxngUrl = it },
                        label = { Text(stringResource(R.string.settings_search_searxng_url)) },
                        placeholder = { Text(stringResource(R.string.settings_search_searxng_url_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_search_reader_fallback), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.settings_search_reader_fallback_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = readerFallback,
                        onCheckedChange = { readerFallback = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(provider, apiKey.trim(), searxngUrl.trim(), readerFallback) }) {
                Text(stringResource(R.string.settings_search_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
private fun ProviderRadioRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChatOptionMark(selected)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Preview(widthDp = 392, heightDp = 820, showBackground = true)
@Composable
private fun ChatThinkingPreview() {
    TinyModelsTheme { ChatThinkingContent(AppSettings(), {}, {}, {}, {}) }
}

@Preview(widthDp = 392, heightDp = 820, showBackground = true)
@Composable
private fun ChatSearchPreview() {
    TinyModelsTheme { ChatSearchContent(AppSettings(), {}, {}, { _, _, _, _ -> }) }
}

@Preview(widthDp = 760, heightDp = 380, fontScale = 1.3f, showBackground = true)
@Composable
private fun ChatPerformanceLandscapePreview() {
    TinyModelsTheme { ChatPerformanceContent(AppSettings(), {}, {}) }
}

@Preview(widthDp = 392, heightDp = 820, showBackground = true)
@Composable
private fun ChatPerformancePreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        ChatPerformanceContent(AppSettings(), {}, {})
    }
}

@Preview(widthDp = 320, heightDp = 820, fontScale = 1.6f, locale = "de")
@Composable
private fun ChatSearchLargeTextPreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        ChatSearchContent(AppSettings(webSearchEnabled = false), {}, {}, { _, _, _, _ -> })
    }
}
