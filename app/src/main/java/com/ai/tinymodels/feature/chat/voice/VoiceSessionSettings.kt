package com.ai.tinymodels.feature.chat.voice

import com.ai.tinymodels.feature.chat.components.replyLanguageName
import com.ai.tinymodels.domain.voice.VoiceTone
import com.ai.tinymodels.domain.voice.VoicePreferences
import com.ai.tinymodels.domain.voice.CaptionSize
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.animateContentSize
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
    onDismiss: () -> Unit,
    voice: VoicePreferences,
    replyLanguage: String,
    canConfigureVoice: Boolean,
    onVoice: () -> Unit,
    onReplyLanguage: () -> Unit,
    onInputLanguage: () -> Unit = {},
    onVoiceChange: ((VoicePreferences) -> VoicePreferences) -> Unit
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
        ) {
            SpeechSettings(voice, replyLanguage, canConfigureVoice, onVoice, onReplyLanguage, onInputLanguage, onVoiceChange)
        }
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
    modifier: Modifier = Modifier,
    speech: @Composable () -> Unit = {}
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
        speech()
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

/** Whose voice it is, which language and tone it speaks in, and what is shown while it does. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SpeechSettings(
    voice: VoicePreferences, replyLanguage: String, enabled: Boolean,
    onVoice: () -> Unit, onReplyLanguage: () -> Unit, onInputLanguage: () -> Unit, onChange: ((VoicePreferences) -> VoicePreferences) -> Unit
) {
    val color = MaterialTheme.colorScheme
    SettingsRow(Icons.Outlined.RecordVoiceOver, stringResource(R.string.voice_choice_title), voiceName(voice.voiceId), enabled, onVoice)
    SettingsRow(Icons.Outlined.Translate, stringResource(R.string.voice_input_language),
        com.ai.tinymodels.domain.voice.ReplyLanguage.of(voice.inputLanguage)?.ownName
            ?: stringResource(R.string.voice_input_device_language), enabled, onInputLanguage)
    SettingsRow(Icons.Outlined.Translate, stringResource(R.string.reply_language_title), replyLanguageName(replyLanguage), enabled, onReplyLanguage)
    Surface(color = color.surfaceContainerHigh, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .toggleable(voice.captions, role = Role.Switch) { on -> onChange { it.copy(captions = on) } }.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.ClosedCaption, null, tint = color.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.voice_captions), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.voice_captions_body), style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant)
                }
                Switch(voice.captions, null)
            }
            if (voice.captions) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                CaptionSize.entries.forEachIndexed { index, size ->
                    SegmentedButton(voice.captionSize == size, { onChange { it.copy(captionSize = size) } },
                        SegmentedButtonDefaults.itemShape(index, CaptionSize.entries.size)) { Text(stringResource(size.title), maxLines = 1) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoiceToneCards(voice: VoicePreferences, onChange: ((VoicePreferences) -> VoicePreferences) -> Unit) {
    Text(stringResource(R.string.voice_tone_title), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VoiceTone.entries.forEach { tone ->
            val mood = when (tone) {
                VoiceTone.NATURAL -> com.ai.tinymodels.core.ui.tiny.TinyMood.IDLE
                VoiceTone.FRIENDLY, VoiceTone.CHEERFUL -> com.ai.tinymodels.core.ui.tiny.TinyMood.HAPPY
                VoiceTone.CALM -> com.ai.tinymodels.core.ui.tiny.TinyMood.LISTENING
                VoiceTone.PROFESSIONAL, VoiceTone.TEACHER -> com.ai.tinymodels.core.ui.tiny.TinyMood.THINKING
            }
            FilterChip(voice.tone == tone, { onChange { it.copy(tone = tone) } },
                { Text(stringResource(tone.title)) },
                leadingIcon = { com.ai.tinymodels.core.ui.tiny.Tiny(mood, Modifier.size(24.dp), headOnly = true, moving = false) })
        }
    }
}

private val VoiceTone.title: Int
    get() = when (this) {
        VoiceTone.NATURAL -> R.string.voice_tone_natural
        VoiceTone.FRIENDLY -> R.string.voice_tone_friendly
        VoiceTone.CALM -> R.string.voice_tone_calm
        VoiceTone.CHEERFUL -> R.string.voice_tone_cheerful
        VoiceTone.PROFESSIONAL -> R.string.voice_tone_professional
        VoiceTone.TEACHER -> R.string.voice_tone_teacher
    }

private val CaptionSize.title: Int
    get() = when (this) {
        CaptionSize.SMALL -> R.string.voice_caption_small
        CaptionSize.MEDIUM -> R.string.voice_caption_medium
        CaptionSize.LARGE -> R.string.voice_caption_large
    }

@Composable
private fun SettingsRow(icon: ImageVector, title: String, value: String, enabled: Boolean, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme
    Surface(onClick = onClick, enabled = enabled, color = color.surfaceContainerHigh, shape = MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (enabled) color.primary else color.onSurfaceVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(value, style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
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
