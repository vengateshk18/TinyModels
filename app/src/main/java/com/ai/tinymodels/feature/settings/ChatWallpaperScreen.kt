package com.ai.tinymodels.feature.settings

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ads.RewardAdDialog
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.ChatWallpaper
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.feature.chat.wallpaper.ChatWallpaperLayer
import com.ai.tinymodels.feature.chat.wallpaper.labelRes

@Composable
internal fun ChatWallpaperScreen(onBack: () -> Unit, viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val saveState by viewModel.chatWallpaperSaveState.collectAsStateWithLifecycle()
    ChatWallpaperContent(
        applied = settings.chatWallpaper,
        saveState = saveState,
        appFontScale = settings.fontScale,
        specialUntil = settings.specialWallpapersUntil,
        onSelectWallpaper = viewModel::setChatWallpaper,
        onUnlockWallpaper = viewModel::unlockSpecialWallpaper,
        onClearFailure = viewModel::clearChatWallpaperSaveFailure,
        onBack = onBack,
        ad = { NativeAdSlot(AdPlacement.ChatBackground, verticalSpacing = 8.dp) }
    )
}

@Composable
internal fun ChatWallpaperContent(
    applied: ChatWallpaper,
    saveState: ChatWallpaperSaveState,
    onSelectWallpaper: (ChatWallpaper) -> Unit,
    onClearFailure: () -> Unit,
    onBack: () -> Unit,
    appFontScale: Float = 1f,
    specialUntil: Long = 0L,
    onUnlockWallpaper: (ChatWallpaper) -> Unit = {},
    ad: @Composable () -> Unit = {}
) {
    val saving = saveState == ChatWallpaperSaveState.Saving
    val failed = saveState == ChatWallpaperSaveState.Failed
    val colors = MaterialTheme.colorScheme
    val leave = {
        if (failed) onClearFailure()
        onBack()
    }
    BackHandler(enabled = failed, onBack = leave)
    BackHandler(enabled = saving) {}

    var offered by remember { mutableStateOf<ChatWallpaper?>(null) }
    offered?.let { wallpaper ->
        key(wallpaper) {
            RewardAdDialog(
                unit = RewardUnit.ChatBackground,
                title = stringResource(R.string.settings_chat_background_special),
                body = stringResource(R.string.settings_chat_background_special_offer),
                onReward = { onUnlockWallpaper(wallpaper) },
                onDismiss = { offered = null }
            )
        }
    }

    val snackbar = remember { SnackbarHostState() }
    val saveError = stringResource(R.string.settings_chat_background_save_error)
    val savingLabel = stringResource(R.string.settings_chat_background_saving)
    LaunchedEffect(failed, saveError) {
        if (failed) {
            snackbar.showSnackbar(saveError, withDismissAction = true, duration = SnackbarDuration.Indefinite)
            onClearFailure()
        }
    }

    Scaffold(
        containerColor = colors.surfaceContainerLow,
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        topBar = {
            SettingsDetailTopBar(
                title = stringResource(R.string.settings_chat_background_title),
                onBack = leave,
                backEnabled = !saving
            )
        }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp)) {
            val scale = LocalDensity.current.fontScale * appFontScale
            val gap = 10.dp
            // Beside the choices the sample shows a background as tall as a chat has it.
            val wide = sideBySide(maxWidth.value, maxHeight.value)
            val gridWidth = if (wide) maxWidth * .6f - 14.dp else maxWidth
            val columns = lookColumns(gridWidth.value + gap.value, scale, (if (gridWidth < 480.dp) 104f else 132f) + gap.value, most = 8)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (wide) ConversationSample(applied, Modifier.weight(.4f).fillMaxHeight().padding(vertical = 14.dp), scrolls = true)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.weight(.6f).fillMaxHeight().selectableGroup().semantics {
                        if (saving) stateDescription = savingLabel
                    },
                    contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(gap)
                ) {
                    if (!wide) item(key = "sample", span = { GridItemSpan(maxLineSpan) }) {
                        // Inserting status text here shifts every tile while a preference saves.
                        ConversationSample(applied)
                    }
                    items(ChatWallpaper.entries.filterNot { it.special }, key = { it.id }) { wallpaper ->
                        WallpaperTile(
                            wallpaper = wallpaper,
                            selected = wallpaper == applied,
                            enabled = !saving,
                            onSelect = { onSelectWallpaper(wallpaper) }
                        )
                    }
                    item(key = "special-title", span = { GridItemSpan(maxLineSpan) }) { SpecialHeader(specialUntil) }
                    items(ChatWallpaper.entries.filter { it.special }, key = { it.id }) { wallpaper ->
                        val locked = specialUntil == 0L
                        WallpaperTile(
                            wallpaper = wallpaper,
                            selected = wallpaper == applied,
                            enabled = !saving,
                            locked = locked,
                            onSelect = { if (locked) offered = wallpaper else onSelectWallpaper(wallpaper) }
                        )
                    }
                    item(key = "native-ad", span = { GridItemSpan(maxLineSpan) }) { ad() }
                }
            }
        }
    }
}

@Composable
private fun SpecialHeader(until: Long) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, start = 4.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.settings_chat_background_special), color = colors.onSurface,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val note = if (until == 0L) stringResource(R.string.settings_chat_background_special_locked)
        else stringResource(R.string.settings_chat_background_special_until, DateUtils.formatDateTime(context, until,
            DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY))
        Text(note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ConversationSample(wallpaper: ChatWallpaper, modifier: Modifier = Modifier.fillMaxWidth(), /** Only where its height is fixed: in the grid it would crash. */ scrolls: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier.clip(shape).background(colors.background)
            .border(1.dp, colors.outlineVariant, shape)
    ) {
        ChatWallpaperLayer(wallpaper, colors.background, Modifier.matchParentSize())
        Column(
            modifier = Modifier.fillMaxWidth().then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 16.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_chat_background_sample_user),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onPrimaryContainer,
                modifier = Modifier.align(Alignment.End).widthIn(max = 300.dp)
                    .background(colors.primaryContainer, RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
            Text(
                text = stringResource(R.string.settings_chat_background_sample_assistant),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                modifier = Modifier.fillMaxWidth()
                    .background(colors.surfaceContainerHigh, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}

@Composable
private fun WallpaperTile(
    wallpaper: ChatWallpaper,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    locked: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val lockedLabel = stringResource(R.string.settings_chat_background_locked)
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier.clip(shape).background(colors.background)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .semantics { if (locked) stateDescription = lockedLabel },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.fillMaxWidth().height(90.dp).clearAndSetSemantics {}) {
            ChatWallpaperLayer(wallpaper, colors.background, Modifier.matchParentSize(), tileSize = 84.dp)
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    Modifier.align(Alignment.End).fillMaxWidth(0.53f).height(13.dp)
                        .background(colors.primaryContainer, RoundedCornerShape(7.dp, 7.dp, 2.dp, 7.dp))
                )
                Box(
                    Modifier.fillMaxWidth(0.71f).height(17.dp)
                        .background(colors.surfaceContainerHigh, RoundedCornerShape(8.dp))
                )
            }
            if (locked) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = colors.onTertiaryContainer,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                        .size(24.dp).background(colors.tertiaryContainer, CircleShape).padding(5.dp)
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                        .size(24.dp).background(colors.primary, CircleShape).padding(4.dp)
                )
            }
        }
        Text(
            text = stringResource(wallpaper.labelRes),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Medium,
            color = if (selected) colors.primary else colors.onSurface,
            modifier = Modifier.fillMaxWidth().background(colors.surface)
                .padding(horizontal = 6.dp, vertical = 9.dp)
        )
    }
}

@Preview(widthDp = 390, heightDp = 820)
@Composable
private fun ChatWallpaperLightPreview() {
    TinyModelsTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        ChatWallpaperContent(ChatWallpaper.ORBITS, ChatWallpaperSaveState.Idle, {}, {}, {})
    }
}

@Preview(widthDp = 760, heightDp = 390)
@Composable
private fun ChatWallpaperWidePreview() {
    TinyModelsTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
        ChatWallpaperContent(ChatWallpaper.BOTANY, ChatWallpaperSaveState.Idle, {}, {}, {})
    }
}

@Preview(widthDp = 320, heightDp = 820, fontScale = 1.5f, locale = "de")
@Composable
private fun ChatWallpaperLargeTextPreview() {
    TinyModelsTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
        ChatWallpaperContent(ChatWallpaper.CIRCUITS, ChatWallpaperSaveState.Idle, {}, {}, {})
    }
}
