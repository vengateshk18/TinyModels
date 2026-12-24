package com.ai.tinymodels.feature.chat.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.feature.chat.model.ChatToolbarContext
import com.ai.tinymodels.feature.chat.model.ChatToolbarTone
import com.ai.tinymodels.feature.chat.model.ChatUiState
import com.ai.tinymodels.feature.chat.model.HeaderPhase
import com.ai.tinymodels.feature.chat.model.ModelChipState
import com.ai.tinymodels.feature.chat.model.chatToolbarContext
import com.ai.tinymodels.feature.chat.model.headerPhase
import com.ai.tinymodels.feature.chat.model.roomTitle

/** Matches the Chats history TopAppBar height and system insets. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatRoomHeader(
    state: ChatUiState,
    searching: Boolean,
    onBack: () -> Unit,
    onInsights: () -> Unit,
    onSettings: () -> Unit,
    onActivity: () -> Unit = {},
    transcribing: Boolean = false,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = TopAppBarDefaults.windowInsets
) {
    ChatStatusToolbar(
        title = state.roomTitle(stringResource(R.string.chat_new_chat)),
        phase = headerPhase(state, searching, transcribing),
        showModelActions = state.model is ModelChipState.Ready,
        settingsEnabled = state.canSend,
        context = chatToolbarContext(state.contextUsage.usedTokens, state.maxContextTokens),
        onBack = onBack, onInsights = onInsights, onSettings = onSettings, onActivity = onActivity,
        modifier = modifier, contentInsets = contentInsets
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatStatusToolbar(
    title: String,
    phase: HeaderPhase,
    showModelActions: Boolean,
    context: ChatToolbarContext?,
    onBack: () -> Unit,
    onInsights: () -> Unit,
    onSettings: () -> Unit,
    onActivity: () -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = WindowInsets(0),
    settingsEnabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val largeText = fontScale > 1.3f
    val status = stringResource(when (phase) {
        HeaderPhase.READY -> R.string.insights_ready
        HeaderPhase.NOT_SELECTED -> R.string.chat_model_select
        HeaderPhase.LOADING -> R.string.chat_loading_title
        HeaderPhase.FAILED -> R.string.chat_model_error
        HeaderPhase.QUEUED -> R.string.chat_server_queued
        HeaderPhase.PREPARING -> R.string.chat_activity_preparing
        HeaderPhase.SEARCHING -> R.string.insights_searching
        HeaderPhase.BROWSING -> R.string.chat_activity_opening
        HeaderPhase.THINKING -> R.string.chat_thinking_label
        HeaderPhase.WRITING -> R.string.chat_activity_responding
        HeaderPhase.COMPACTING -> R.string.chat_room_compacting
        HeaderPhase.LISTENING -> R.string.chat_voice_input_listening
        HeaderPhase.TRANSCRIBING -> R.string.chat_voice_input_processing
        HeaderPhase.SPEAKING -> R.string.voice_mode_speaking_title
    })
    val activityLabel = stringResource(R.string.chat_activity_title)
    val statusColor = if (phase == HeaderPhase.FAILED) colors.error else colors.onSurfaceVariant

    Box(
        modifier.fillMaxWidth().background(
            Brush.horizontalGradient(
                listOf(colors.surfaceContainer, lerp(colors.surfaceContainer, colors.primaryContainer, 0.28f))
            )
        )
    ) {
        Box(
            Modifier.fillMaxWidth().windowInsetsPadding(contentInsets),
            contentAlignment = Alignment.Center
        ) {
            Row(
                Modifier.widthIn(max = 800.dp).fillMaxWidth()
                    .height(TopAppBarDefaults.TopAppBarExpandedHeight).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChatToolbarButton(
                    label = stringResource(R.string.chat_room_back_content_description),
                    onClick = onBack
                ) { tint ->
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(21.dp), tint)
                }
                Column(
                    Modifier.weight(1f).height(if (largeText) 56.dp else 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClickLabel = activityLabel, onClick = onActivity)
                        .semantics {
                            heading()
                            stateDescription = status
                            liveRegion = LiveRegionMode.Polite
                        }
                        .padding(start = 8.dp, end = 6.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        title,
                        style = if (largeText) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        fontSize = if (fontScale > 1.7f) 13.sp else TextUnit.Unspecified,
                        lineHeight = if (largeText) 15.sp else 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.clearAndSetSemantics {},
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(5.dp).background(
                                if (phase == HeaderPhase.FAILED) colors.error else colors.primary, CircleShape
                            )
                        )
                        Text(
                            status, style = MaterialTheme.typography.labelSmall,
                            fontSize = if (fontScale > 1.7f) 10.sp else TextUnit.Unspecified,
                            lineHeight = 12.sp,
                            color = statusColor,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            Icons.Default.KeyboardArrowDown, null,
                            Modifier.size(14.dp), tint = statusColor
                        )
                    }
                }
                if (showModelActions) {
                    val contextAccent = when (context?.tone) {
                        ChatToolbarTone.AT_LIMIT -> colors.error
                        ChatToolbarTone.NEAR_LIMIT -> colors.tertiary
                        else -> colors.primary
                    }
                    ChatToolbarButton(
                        label = stringResource(R.string.chat_room_context_usage_title),
                        detail = context?.let { stringResource(R.string.common_percent, it.percent) },
                        onClick = onInsights
                    ) { tint ->
                        Box(Modifier.offset(y = if (context != null) (-2).dp else 0.dp)) {
                            ChatToolbarGlyph(ChatToolbarIcon.CONTEXT, tint)
                        }
                        if (context != null) {
                            val fraction by animateFloatAsState(context.fraction, label = "Toolbar context usage")
                            Box(
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                                    .size(18.dp, 2.dp).clip(CircleShape).background(colors.outlineVariant)
                            ) {
                                Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(contextAccent))
                            }
                        }
                    }
                    ChatToolbarButton(
                        label = stringResource(R.string.chat_room_session_settings_content_description),
                        onClick = onSettings,
                        enabled = settingsEnabled
                    ) { tint ->
                        ChatToolbarGlyph(ChatToolbarIcon.INFERENCE, tint)
                    }
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomCenter),
            color = colors.outlineVariant.copy(alpha = 0.65f)
        )
    }
}

@Composable
private fun ChatToolbarButton(
    label: String,
    onClick: () -> Unit,
    detail: String? = null,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.BoxScope.(Color) -> Unit
) {
    val shape = RoundedCornerShape(15.dp)
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, enabled = enabled, shape = shape, color = Color.Transparent,
        modifier = Modifier.size(48.dp).semantics {
            role = Role.Button
            contentDescription = label
            if (detail != null) stateDescription = detail
        }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                color = colors.surfaceContainerHigh, shape = shape,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    content(colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.45f))
                }
            }
        }
    }
}

@Preview(widthDp = 320, locale = "de", fontScale = 2f)
@Composable
private fun ChatStatusToolbarCompactPreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.NORD, dynamicColor = false) {
        ExampleToolbar("Reiseideen fürs Wochenende", searching = true)
    }
}

@Preview(widthDp = 392)
@Composable
private fun ChatStatusToolbarDarkPreview() {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
        ExampleToolbar("Weekend train trip ideas", searching = false)
    }
}

@Preview(widthDp = 720, heightDp = 340)
@Composable
private fun ChatStatusToolbarLandscapePreview() {
    TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
        ExampleToolbar("Weekend train trip ideas", searching = false)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(widthDp = 392)
@Composable
private fun ChatsAndRoomToolbarParityPreview() {
    TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
        Column {
            TopAppBar(
                title = { Text(stringResource(R.string.chat_tab_title)) },
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
            ExampleToolbar("Weekend train trip ideas", searching = true)
        }
    }
}

@Composable
private fun ExampleToolbar(title: String, searching: Boolean) {
    ChatStatusToolbar(
        title = title,
        phase = if (searching) HeaderPhase.SEARCHING else HeaderPhase.READY,
        showModelActions = true, context = chatToolbarContext(2_864, 8_192),
        onBack = {}, onInsights = {}, onSettings = {}, onActivity = {}
    )
}
