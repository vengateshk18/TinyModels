package com.ai.tinymodels.feature.chat.voice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.components.bottomSheetTopSafePadding
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode

@Composable
internal fun VoiceSettingsButton(webSearchActive: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.size(40.dp), shape = CircleShape,
                color = if (webSearchActive) color.secondaryContainer else color.surfaceContainerHigh,
                border = BorderStroke(1.dp, color.outlineVariant)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.voice_config_title),
                        modifier = Modifier.size(21.dp),
                        tint = when {
                            !enabled -> color.onSurfaceVariant.copy(alpha = 0.45f)
                            webSearchActive -> color.onSecondaryContainer
                            else -> color.onSurfaceVariant
                        }
                    )
                }
            }
            if (webSearchActive && enabled) {
                Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(6.dp).background(color.primary, CircleShape))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceSessionSettingsSheet(
    search: VoiceSearchControl,
    searchAvailable: Boolean,
    canConfigureInference: Boolean,
    onSearchChange: (Boolean) -> Unit,
    onInference: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0) },
        modifier = Modifier.bottomSheetTopSafePadding()
    ) {
        VoiceSessionSettingsContent(
            search, searchAvailable, canConfigureInference, onSearchChange, onInference, onDismiss,
            modifier = Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(
                WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            )
        )
    }
}

@Composable
internal fun VoiceSessionSettingsContent(
    search: VoiceSearchControl,
    searchAvailable: Boolean,
    canConfigureInference: Boolean,
    onSearchChange: (Boolean) -> Unit,
    onInference: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color = MaterialTheme.colorScheme
    val searchDescription = stringResource(when {
        !searchAvailable -> R.string.chat_options_web_search_unavailable
        !search.enabled -> R.string.voice_config_busy
        else -> R.string.voice_config_search_detail
    })
    Column(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.voice_config_title), style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.common_close)) }
        }
        Surface(color = color.surfaceContainerHigh, shape = MaterialTheme.shapes.large) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .toggleable(value = search.checked, enabled = search.enabled, role = Role.Switch, onValueChange = onSearchChange)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Language, null, tint = color.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.chat_options_web_search), style = MaterialTheme.typography.titleMedium)
                    Text(searchDescription, style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant)
                }
                Switch(checked = search.checked, onCheckedChange = null, enabled = search.enabled)
            }
        }
        Surface(
            onClick = onInference, enabled = canConfigureInference,
            color = color.surfaceContainerHigh, shape = MaterialTheme.shapes.large
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Tune, null, tint = if (canConfigureInference) color.primary else color.onSurfaceVariant)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.chat_settings_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.chat_settings_subtitle), style = MaterialTheme.typography.bodySmall,
                        color = color.onSurfaceVariant
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
        }
    }
}

@Preview(widthDp = 392)
@Composable
private fun VoiceSessionSettingsPreview() {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
        Surface {
            VoiceSessionSettingsContent(
                search = VoiceSearchControl(checked = true, enabled = true),
                searchAvailable = true, canConfigureInference = true,
                onSearchChange = {}, onInference = {}, onDismiss = {}
            )
        }
    }
}
