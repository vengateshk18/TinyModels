package com.ai.tinymodels.feature.home

import com.ai.tinymodels.feature.tiny.TinyHomeCard
import com.ai.tinymodels.domain.tiny.TinyAction
import com.ai.tinymodels.core.ui.tiny.LocalTinyLook
import android.os.BatteryManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Battery0Bar
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.feature.imagegen.ImageStudioEntryCard
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.components.TinyModelsLogo
import com.ai.tinymodels.core.ui.withTabularFigures
import com.ai.tinymodels.feature.home.components.DeviceInsights
import com.ai.tinymodels.feature.home.model.DayActivityStats
import com.ai.tinymodels.feature.home.model.DownloadedModelInfo
import com.ai.tinymodels.feature.home.model.HomeUiState
import com.ai.tinymodels.feature.home.model.StorageBreakdown
import com.ai.tinymodels.feature.home.model.UsageStats
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as JavaTextStyle
import kotlin.math.roundToInt

/**
 * Returning-user dashboard with chat shortcuts, installed models, activity,
 * and live device health.
 */
@Composable
internal fun DashboardHome(
    state: HomeUiState.Dashboard,
    onResumeChat: (String) -> Unit,
    onNewChat: (String?) -> Unit,
    onManageModels: () -> Unit,
    onVoiceMode: () -> Unit,
    onWebSearchChat: (String?) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPaper: (String) -> Unit = {},
    onOpenGames: () -> Unit = {},
    onOpenChallenge: () -> Unit = {},
    onCreateImage: (() -> Unit)? = null,
    onOpenTiny: () -> Unit = {},
    onDocuments: () -> Unit = {},
    deviceViewModel: DeviceViewModel = hiltViewModel()
) {
    val liveDevice by deviceViewModel.state.collectAsStateWithLifecycle()
    var showAdvisorySheet by rememberSaveable { mutableStateOf(false) }
    var showDeviceDetails by rememberSaveable { mutableStateOf(false) }

    val advisory = HomeAdvisoryPolicy.resolve(
        thermalState = liveDevice.thermalState,
        batteryLevel = liveDevice.batteryLevel,
        charging = liveDevice.batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING ||
            liveDevice.batteryStatus == BatteryManager.BATTERY_STATUS_FULL
    )
    val quickActions = HomeQuickActions.grid(
        hasModel = state.models.isNotEmpty(),
        webSearchEnabled = state.webSearchAvailable
    )
    val storageSummary = StorageSummaryPolicy.evaluate(
        freeBytes = state.storage.freeBytes,
        largestModelBytes = state.models.maxOfOrNull { it.sizeBytes } ?: 0L
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val tiny = LocalTinyLook.current
        if (tiny.onHome) TinyHomeCard(
            hasModel = state.models.isNotEmpty(),
            hot = advisory == HomeAdvisory.THERMAL_HOT || advisory == HomeAdvisory.THERMAL_WARM,
            batteryLow = advisory == HomeAdvisory.BATTERY_LOW,
            canPaint = onCreateImage != null,
            onAction = { action ->
                when (action) {
                    TinyAction.MODELS -> onManageModels()
                    TinyAction.CHALLENGE -> onOpenChallenge()
                    TinyAction.DOCUMENT -> onDocuments()
                    TinyAction.IMAGE -> onCreateImage?.invoke()
                    TinyAction.VOICE -> onVoiceMode()
                }
            },
            onWardrobe = onOpenTiny
        )

        ContinueCard(state, onResumeChat, onNewChat, showEmblem = !tiny.onHome)

        if (advisory != null) {
            AdvisoryCard(advisory = advisory, onClick = { showAdvisorySheet = true })
        }

        QuickActionRow(quickActions) { tile ->
            when (tile.action) {
                HomeQuickAction.NEW_CHAT -> onNewChat(null)
                HomeQuickAction.VOICE_MODE -> onVoiceMode()
                HomeQuickAction.WEB_SEARCH ->
                    if (tile.enabled) onWebSearchChat(null) else onOpenSettings()
            }
        }

        onCreateImage?.let { ImageStudioEntryCard(onClick = it) }

        TodayPaperCard(onOpen = onOpenPaper)

        WeekActivityCard(usage = state.usage)

        com.ai.tinymodels.feature.daily.DailyChallengeCard(onOpen = onOpenChallenge)

        com.ai.tinymodels.feature.games.GamesHomeCard(onOpen = onOpenGames)

        StorageSection(
            models = state.models,
            storage = state.storage,
            lowSpace = storageSummary.lowSpace,
            onNewChat = onNewChat,
            onManageModels = onManageModels
        )

        DeviceHealth(
            device = liveDevice,
            expanded = showDeviceDetails,
            onToggle = { showDeviceDetails = !showDeviceDetails }
        )

        NativeAdSlot(AdPlacement.Home)
    }

    if (showAdvisorySheet && advisory != null) {
        AdvisorySheet(
            advisory = advisory,
            onDismiss = { showAdvisorySheet = false }
        )
    }
}

@Composable
private fun QuickActionRow(
    tiles: List<HomeQuickActionTile>,
    onAction: (HomeQuickActionTile) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tiles.forEach { tile ->
            val colors = MaterialTheme.colorScheme
            val opensSettings = tile.action == HomeQuickAction.WEB_SEARCH && !tile.enabled
            val shape = RoundedCornerShape(16.dp)
            Surface(
                onClick = { onAction(tile) },
                enabled = tile.enabled || opensSettings,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = shape,
                border = BorderStroke(1.dp, colors.outlineVariant),
                color = colors.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier.size(30.dp).background(colors.secondaryContainer, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (tile.enabled) tile.action.icon else Icons.Filled.Lock,
                            contentDescription = null,
                            tint = colors.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        stringResource(tile.action.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    if (opensSettings) {
                        Text(
                            stringResource(R.string.home_dashboard_enable_search),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Continue chat
// ---------------------------------------------------------------------------

@Composable
private fun ContinueCard(
    state: HomeUiState.Dashboard,
    onResumeChat: (String) -> Unit,
    onNewChat: (String?) -> Unit,
    showEmblem: Boolean
) {
    val resources = LocalContext.current.resources
    val colors = MaterialTheme.colorScheme
    val chat = state.lastChat
    val modelLabel = state.lastUsedModel?.modelId?.let { state.modelLabel(it) }
    val panel = Brush.linearGradient(
        listOf(colors.primaryContainer, lerp(colors.primaryContainer, colors.secondaryContainer, 0.30f))
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().background(panel).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        stringResource(if (chat == null) R.string.home_dashboard_ready else R.string.home_dashboard_last_chat),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        chat?.title ?: stringResource(R.string.home_continue_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (chat != null) {
                        val time = Formatters.formatRelativeTime(chat.updatedAt, resources)
                        val chatModel = state.modelLabel(chat.modelId)
                        Text(
                            if (chatModel.isBlank()) time else stringResource(R.string.home_chat_meta, chatModel, time),
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else if (modelLabel != null) {
                        Text(modelLabel, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (showEmblem) Box(Modifier.clearAndSetSemantics {}) {
                    ChatBlobEmblem(emblemSize = 72.dp)
                }
            }
            if (chat != null && chat.preview.isNotBlank()) {
                Text(
                    chat.preview,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = { if (chat != null) onResumeChat(chat.id) else onNewChat(null) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    if (chat == null) Icons.Filled.Add else Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (chat == null) R.string.home_new_chat else R.string.home_resume_chat))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Week activity
// ---------------------------------------------------------------------------

@Composable
private fun WeekActivityCard(usage: UsageStats) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val counts = usage.weekCounts
    val max = counts.maxOrNull()?.coerceAtLeast(1) ?: 1
    var selectedEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedDay = selectedWeekActivityDay(usage.weekEndDate, usage.weekActivity, selectedEpochDay)
    val dateFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        stringResource(R.string.home_dashboard_last_seven_days),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        pluralStringResource(R.plurals.home_dashboard_messages_sent, usage.messagesThisWeek, usage.messagesThisWeek),
                        style = MaterialTheme.typography.titleLarge.withTabularFigures(),
                        fontWeight = FontWeight.Bold
                    )
                }
                if (usage.streakDays > 0) {
                    Surface(
                        modifier = Modifier.weight(0.55f, fill = false),
                        color = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StreakFlame(Modifier.size(17.dp))
                            Text(
                                pluralStringResource(R.plurals.home_dashboard_streak, usage.streakDays, usage.streakDays),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                counts.forEachIndexed { index, count ->
                    val date = usage.weekEndDate.minusDays((counts.lastIndex - index).toLong())
                    val selected = date == selectedDay?.date
                    val description = stringResource(
                        R.string.home_chat_meta,
                        date.format(dateFormatter),
                        pluralStringResource(R.plurals.home_dashboard_messages_sent, count, count)
                    )
                    val tint = when {
                        selected -> colors.primary
                        count == 0 -> colors.outlineVariant
                        else -> colors.primary.copy(alpha = 0.45f)
                    }
                    val shape = RoundedCornerShape(9.dp)
                    Column(
                        modifier = Modifier.weight(1f)
                            .clip(shape)
                            .background(if (selected) colors.primaryContainer else Color.Transparent)
                            .selectable(selected = selected, role = Role.Tab) { selectedEpochDay = date.toEpochDay() }
                            .semantics { contentDescription = description }
                            .padding(horizontal = 2.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(58.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                Modifier.widthIn(max = 40.dp).fillMaxWidth(0.8f)
                                    .then(if (count == 0) Modifier.height(2.dp) else Modifier.fillMaxHeight(count.toFloat() / max))
                                    .background(tint, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                            )
                        }
                        Text(
                            text = date.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, locale),
                            modifier = Modifier.clearAndSetSemantics {},
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (selectedDay != null) {
                DailyActivityRecap(selectedDay.date.format(dateFormatter), selectedDay.activity)
            }
        }
    }
}

@Composable
private fun DailyActivityRecap(date: String, activity: DayActivityStats) {
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    Column(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            text = date,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            DailyActivityTile(
                Icons.Filled.ChatBubbleOutline,
                stringResource(R.string.home_recap_messages_sent),
                numbers.format(activity.messagesSent.toLong()),
                Modifier.weight(1f).fillMaxHeight()
            )
            DailyActivityTile(
                Icons.AutoMirrored.Filled.Chat,
                stringResource(R.string.home_recap_chats_used),
                numbers.format(activity.chatsUsed.toLong()),
                Modifier.weight(1f).fillMaxHeight()
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            DailyActivityTile(
                Icons.Filled.Bolt,
                stringResource(R.string.home_recap_estimated_tokens),
                numbers.format(activity.estimatedTokens),
                Modifier.weight(1f).fillMaxHeight()
            )
            DailyActivityTile(
                Icons.Filled.Language,
                stringResource(R.string.home_recap_sourced_replies),
                numbers.format(activity.repliesWithSources.toLong()),
                Modifier.weight(1f).fillMaxHeight()
            )
        }
    }
}

@Composable
private fun DailyActivityTile(icon: ImageVector, label: String, number: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerHighest
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = number,
                style = MaterialTheme.typography.headlineSmall.withTabularFigures(),
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StorageSection(
    models: List<DownloadedModelInfo>,
    storage: StorageBreakdown,
    lowSpace: Boolean,
    onNewChat: (String?) -> Unit,
    onManageModels: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val segments = StorageSegmentsPolicy.of(storage.modelBytes, storage.freeBytes, storage.totalBytes)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.home_dashboard_models_storage)) }
                TextButton(onClick = onManageModels) { Text(stringResource(R.string.home_manage_models)) }
            }
            if (segments.modelsFraction + segments.otherFraction + segments.freeFraction > 0f) {
                StorageBar(segments)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StorageLegendItem(
                        stringResource(R.string.nav_models),
                        storage.modelBytes, colors.primary, Modifier.weight(1f)
                    )
                    StorageLegendItem(
                        stringResource(R.string.home_dashboard_other_storage),
                        segments.otherBytes, colors.outline, Modifier.weight(1f)
                    )
                    StorageLegendItem(
                        stringResource(R.string.home_setup_free_storage),
                        storage.freeBytes, colors.surfaceContainerHighest, Modifier.weight(1f), lowSpace
                    )
                }
            }
            models.take(3).forEach { model ->
                HorizontalDivider(modifier = Modifier.padding(top = 6.dp), color = colors.outlineVariant)
                InstalledModelRow(model) { onNewChat(model.modelId) }
            }
        }
    }
}

@Composable
private fun StorageBar(segments: StorageSegments) {
    val colors = MaterialTheme.colorScheme
    val modelSegment = colors.primary
    val otherSegment = colors.outline
    val freeSegment = colors.surfaceContainerHighest
    Canvas(
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(freeSegment)
    ) {
        val modelsWidth = size.width * segments.modelsFraction
        drawRect(modelSegment, size = Size(modelsWidth, size.height))
        drawRect(
            otherSegment,
            topLeft = Offset(modelsWidth, 0f),
            size = Size(size.width * segments.otherFraction, size.height)
        )
    }
}

@Composable
private fun StorageLegendItem(
    label: String,
    bytes: Long,
    marker: Color,
    modifier: Modifier,
    warning: Boolean = false
) {
    val resources = LocalContext.current.resources
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).background(marker, CircleShape))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
        Text(
            if (bytes == 0L) "0 B" else Formatters.formatBytes(bytes, resources),
            style = MaterialTheme.typography.labelMedium.withTabularFigures(),
            color = if (warning) colors.error else colors.onSurfaceVariant
        )
    }
}

@Composable
private fun InstalledModelRow(model: DownloadedModelInfo, onClick: () -> Unit) {
    val resources = LocalContext.current.resources
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.home_new_chat_with_model, model.displayName), onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.clearAndSetSemantics {}) { ModelAvatarBadge(model.modelId, size = 35.dp, displayName = model.displayName) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(model.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(
                    R.string.home_setup_model_meta,
                    Formatters.formatBytes(model.sizeBytes, resources),
                    model.format.displayName
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun modelAvatarPalette(): List<Pair<Color, Color>> = listOf(
    MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
    MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
    MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
    MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
internal fun ModelAvatarBadge(modelId: String, size: Dp = 40.dp, displayName: String? = null) {
    val palette = modelAvatarPalette()
    val (container, content) = palette[ModelAvatar.colorIndex(modelId, palette.size)]
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = ModelAvatar.initial(modelId, displayName),
            style = if (size >= 40.dp) MaterialTheme.typography.titleMedium
            else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = content
        )
    }
}

// ---------------------------------------------------------------------------
// Advisory card and details
// ---------------------------------------------------------------------------

@Composable
private fun AdvisoryCard(advisory: HomeAdvisory, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val isHot = advisory == HomeAdvisory.THERMAL_HOT
    val accent = if (isHot) colors.onErrorContainer else colors.onTertiaryContainer
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (isHot) colors.errorContainer else lerp(colors.surfaceContainer, colors.tertiaryContainer, 0.55f),
        contentColor = if (isHot) colors.onErrorContainer else colors.onSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        color = if (isHot) colors.error.copy(alpha = 0.12f) else colors.tertiaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(advisory.icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(advisory.titleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(advisory.tipRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isHot) colors.onErrorContainer else colors.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (isHot) colors.onErrorContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdvisorySheet(advisory: HomeAdvisory, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = advisory.icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(advisory.titleRes),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(advisory.messageRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.common_dismiss))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Device gauges
// ---------------------------------------------------------------------------

@Composable
private fun DeviceHealth(
    device: DeviceInfoState,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val ramPercent = device.ramUsagePercent.roundToInt().coerceIn(0, 100)
    val batteryKnown = device.batteryLevel >= 0
    val batteryPercent = device.batteryLevel.coerceIn(0, 100)
    val thermalLevel = when {
        device.thermalState >= 3 -> GaugeLevel.CRITICAL
        device.thermalState >= 1 -> GaugeLevel.WARN
        else -> GaugeLevel.OK
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onToggle)
                    .heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.device_insights_title)) }
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GaugeRing(
                    icon = Icons.Filled.Memory,
                    percent = ramPercent,
                    label = stringResource(R.string.device_info_ram),
                    level = GaugeLevelPolicy.of(ramPercent, GaugeDirection.HIGHER_IS_WORSE),
                    modifier = Modifier.weight(1f)
                )
                GaugeRing(
                    icon = if (batteryKnown) Icons.Filled.BatteryFull else Icons.Filled.Battery0Bar,
                    percent = batteryPercent,
                    label = stringResource(R.string.device_insights_battery),
                    level = if (batteryKnown) {
                        GaugeLevelPolicy.of(batteryPercent, GaugeDirection.LOWER_IS_WORSE)
                    } else GaugeLevel.OK,
                    modifier = Modifier.weight(1f),
                    valueText = if (batteryKnown) "$batteryPercent%" else "—"
                )
                GaugeStatus(
                    icon = Icons.Filled.Thermostat,
                    label = stringResource(R.string.device_insights_thermal),
                    status = stringResource(
                        when (thermalLevel) {
                            GaugeLevel.OK -> R.string.home_thermal_ok
                            GaugeLevel.WARN -> R.string.home_advisory_warm
                            GaugeLevel.CRITICAL -> R.string.home_advisory_hot
                        }
                    ),
                    level = thermalLevel,
                    modifier = Modifier.weight(1f)
                )
            }
            AnimatedVisibility(visible = expanded) {
                DeviceInsights(state = device)
            }
        }
    }
}

@Composable
private fun GaugeRing(
    icon: ImageVector,
    percent: Int,
    label: String,
    level: GaugeLevel,
    modifier: Modifier = Modifier,
    valueText: String = "$percent%"
) {
    val color = gaugeColor(level)
    val sweep = animateFloatAsState(
        targetValue = 360f * percent.coerceIn(0, 100) / 100f,
        animationSpec = tween(durationMillis = 300),
        label = "device gauge"
    )
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(54.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 4.dp.toPx()
                drawArc(
                    color = color.copy(alpha = 0.16f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = sweep.value,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = color
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun GaugeStatus(
    icon: ImageVector,
    label: String,
    status: String,
    level: GaugeLevel,
    modifier: Modifier = Modifier
) {
    val color = gaugeColor(level)
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        sweep.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
        )
    }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(54.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 4.dp.toPx()
                drawArc(
                    color = color.copy(alpha = 0.16f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * sweep.value,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = color
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = status,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun gaugeColor(level: GaugeLevel): Color = when (level) {
    GaugeLevel.OK -> MaterialTheme.colorScheme.primary
    GaugeLevel.WARN -> MaterialTheme.colorScheme.tertiary
    GaugeLevel.CRITICAL -> MaterialTheme.colorScheme.error
}

// ---------------------------------------------------------------------------
// Shared helpers
// ---------------------------------------------------------------------------

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

private val HomeAdvisory.messageRes: Int
    get() = when (this) {
        HomeAdvisory.THERMAL_WARM -> R.string.home_advisory_thermal_warm
        HomeAdvisory.THERMAL_HOT -> R.string.home_advisory_thermal_hot
        HomeAdvisory.BATTERY_LOW -> R.string.home_advisory_battery_low
    }

private val HomeAdvisory.titleRes: Int
    get() = when (this) {
        HomeAdvisory.THERMAL_WARM -> R.string.home_advisory_device_warm
        HomeAdvisory.THERMAL_HOT -> R.string.home_advisory_device_hot
        HomeAdvisory.BATTERY_LOW -> R.string.home_advisory_battery
    }

private val HomeAdvisory.tipRes: Int
    get() = when (this) {
        HomeAdvisory.THERMAL_WARM -> R.string.home_advisory_warm_tip
        HomeAdvisory.THERMAL_HOT -> R.string.home_advisory_hot_tip
        HomeAdvisory.BATTERY_LOW -> R.string.home_advisory_battery_tip
    }

private val HomeAdvisory.icon: ImageVector
    get() = if (this == HomeAdvisory.BATTERY_LOW) Icons.Filled.Battery0Bar else Icons.Filled.Thermostat

internal val HomeGreeting.labelRes: Int
    get() = when (this) {
        HomeGreeting.MORNING -> R.string.home_greeting_morning
        HomeGreeting.AFTERNOON -> R.string.home_greeting_afternoon
        HomeGreeting.EVENING -> R.string.home_greeting_evening
        HomeGreeting.NIGHT -> R.string.home_greeting_night
    }

private val HomeQuickAction.labelRes: Int
    get() = when (this) {
        HomeQuickAction.NEW_CHAT -> R.string.home_new_chat
        HomeQuickAction.VOICE_MODE -> R.string.home_quick_voice
        HomeQuickAction.WEB_SEARCH -> R.string.home_quick_web_search
    }

private val HomeQuickAction.icon: ImageVector
    get() = when (this) {
        HomeQuickAction.NEW_CHAT -> Icons.Filled.Add
        HomeQuickAction.VOICE_MODE -> Icons.Filled.Mic
        HomeQuickAction.WEB_SEARCH -> Icons.Filled.Search
    }

private fun HomeUiState.Dashboard.modelLabel(modelId: String): String =
    models.firstOrNull { it.modelId == modelId }?.displayName
        ?: modelId.substringAfterLast('/')
