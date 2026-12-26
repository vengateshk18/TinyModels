package com.ai.tinymodels.feature.home

import android.os.BatteryManager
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Battery0Bar
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.tiny.LocalTinyLook
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.TinyStance
import com.ai.tinymodels.core.ui.withTabularFigures
import com.ai.tinymodels.domain.tiny.TinyAction
import com.ai.tinymodels.feature.daily.DailyChallengeCard
import com.ai.tinymodels.feature.games.GamesHomeCard
import com.ai.tinymodels.feature.home.components.DeviceInsights
import com.ai.tinymodels.feature.home.model.DayActivityStats
import com.ai.tinymodels.feature.home.model.HomeUiState
import com.ai.tinymodels.feature.home.model.UsageStats
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as JavaTextStyle
import kotlin.math.roundToInt

/** What [PhoneHero] and [HomeTiles] stand for on an upright phone. */
private val TILE_CARDS = setOf(HomeCard.HERO, HomeCard.IMAGE, HomeCard.CHALLENGE)

/** Home once a text model is here. Every part is a card, so the same ones fill one, two or three columns. */
@Composable
internal fun DashboardHome(
    state: HomeUiState.Dashboard,
    onNewChat: (String?) -> Unit,
    onAsk: (String) -> Unit,
    onManageModels: () -> Unit,
    onVoiceMode: () -> Unit,
    onWebSearchChat: (String?) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPaper: (String) -> Unit = {},
    onOpenGames: () -> Unit = {},
    onOpenChallenge: () -> Unit = {},
    onCreateImage: (() -> Unit)? = null,
    onUseImageModel: (String) -> Unit = {},
    onOpenImageModel: (String) -> Unit = {},
    onOpenModel: (String) -> Unit = {},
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
    val storageSummary = StorageSummaryPolicy.evaluate(
        freeBytes = state.storage.freeBytes,
        largestModelBytes = state.models.maxOfOrNull { it.sizeBytes } ?: 0L
    )
    val webSearch = HomeQuickActions.grid(hasModel = state.models.isNotEmpty(), webSearchEnabled = state.webSearchAvailable)
        .first { it.action == HomeQuickAction.WEB_SEARCH }.enabled
    val showTiny = LocalTinyLook.current.onHome

    val hot = advisory == HomeAdvisory.THERMAL_HOT || advisory == HomeAdvisory.THERMAL_WARM
    val batteryLow = advisory == HomeAdvisory.BATTERY_LOW
    val openWebSearch = { if (webSearch) onWebSearchChat(null) else onOpenSettings() }
    val follow = { action: TinyAction ->
        when (action) {
            TinyAction.MODELS -> onManageModels()
            TinyAction.CHALLENGE -> onOpenChallenge()
            TinyAction.DOCUMENT -> onDocuments()
            TinyAction.IMAGE -> onCreateImage?.invoke() ?: Unit
            TinyAction.VOICE -> onVoiceMode()
        }
    }

    @Composable
    fun Show(card: HomeCard) = when (card) {
        HomeCard.HERO -> HomeHero(
            showTiny = showTiny,
            hot = hot,
            batteryLow = batteryLow,
            canPaint = onCreateImage != null,
            modelLabel = state.lastUsedModel?.modelId?.let { state.modelLabel(it) },
            webSearch = webSearch,
            onAsk = { if (it.isBlank()) onNewChat(null) else onAsk(it) },
            onVoice = onVoiceMode,
            onDocuments = onDocuments,
            onWebSearch = openWebSearch,
            onAction = follow
        )
        HomeCard.ADVISORY -> advisory?.let { AdvisoryCard(advisory = it, onClick = { showAdvisorySheet = true }) }
        HomeCard.CHALLENGE -> {
            val challenge = @Composable { DailyChallengeCard(onOpen = onOpenChallenge) }
            if (showTiny) PeekOver("puzzle", TinyMood.CURIOUS, tinyAtStart(card), card = challenge) else challenge()
        }
        HomeCard.IMAGE -> onCreateImage?.let { CreateImageCard(showTiny, tinyAtStart(card), it) }
        HomeCard.PAPER -> TodayPaperCard(onOpen = onOpenPaper)
        HomeCard.WEEK -> WeekActivityCard(usage = state.usage, showTiny = showTiny)
        HomeCard.MODELS -> ModelsCard(
            state, storageSummary.lowSpace, onNewChat, onManageModels, onOpenModel,
            images = if (onCreateImage == null) null else ({ ImageModelRows(onUseImageModel, onOpenImageModel) })
        )
        HomeCard.GAMES -> GamesHomeCard(onOpen = onOpenGames)
        HomeCard.DEVICE -> DeviceHealth(
            device = liveDevice,
            expanded = showDeviceDetails,
            onToggle = { showDeviceDetails = !showDeviceDetails }
        )
        HomeCard.AD -> NativeAdSlot(AdPlacement.Home)
    }

    val stage = remember { TinyStage() }
    CompositionLocalProvider(LocalTinyStage provides stage) {
        BoxWithConstraints(modifier.fillMaxWidth().tinyStage(stage)) {
            val width = maxWidth
            val fontScale = LocalDensity.current.fontScale
            val columns = homeCards(homeColumnCount(width.value, fontScale))
            Row(
                Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                for (cards in columns) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (showsTiles(columns.size)) {
                        PhoneHero(
                            showTiny, hot, batteryLow, onCreateImage != null, webSearch, shortcutsPerRow(width.value, fontScale),
                            { onNewChat(null) }, onVoiceMode, onDocuments, openWebSearch, follow
                        )
                        HomeTiles(showTiny, width - 40.dp, tilesFitInOneRow(width.value, fontScale), onCreateImage, onOpenChallenge)
                        for (card in cards - TILE_CARDS) key(card) { Show(card) }
                    } else for (card in cards) key(card) { Show(card) }
                }
            }
        }
    }

    if (showAdvisorySheet && advisory != null) {
        AdvisorySheet(
            advisory = advisory,
            onDismiss = { showAdvisorySheet = false }
        )
    }
}

// ---------------------------------------------------------------------------
// Week activity
// ---------------------------------------------------------------------------

@Composable
private fun WeekActivityCard(usage: UsageStats, showTiny: Boolean) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val counts = usage.weekCounts
    val max = counts.maxOrNull()?.coerceAtLeast(1) ?: 1
    val busiest = if (showTiny && counts.any { it > 0 }) counts.lastIndexOf(max) else -1
    // Room above the bars for Tiny, so it never reaches the text.
    val room = if (busiest >= 0) 46.dp else 0.dp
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
                            modifier = Modifier.fillMaxWidth().height(58.dp + room),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                Modifier.widthIn(max = 40.dp).fillMaxWidth(0.8f)
                                    .height(if (count == 0) 2.dp else 58.dp * (count.toFloat() / max))
                                    .background(tint, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                            )
                            if (index == busiest) StageTiny("week", TinyMood.HAPPY, Modifier.align(Alignment.TopCenter).requiredSize(48.dp), TinyStance.ON_EDGE)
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

/** The models on this phone, text or image, then the one worth getting, then the space they take. */
@Composable
private fun ModelsCard(
    state: HomeUiState.Dashboard,
    lowSpace: Boolean,
    onNewChat: (String?) -> Unit,
    onManageModels: () -> Unit,
    onOpenModel: (String) -> Unit,
    images: (@Composable () -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalContext.current.resources
    val storage = state.storage
    val segments = StorageSegmentsPolicy.of(storage.modelBytes, storage.freeBytes, storage.totalBytes)
    var showImages by rememberSaveable { mutableStateOf(false) }
    val pick = remember(state) {
        RecommendedModels.pickForDevice(state.device.aiCapabilityLevel, state.device.availableRamForAiMb, storage.freeBytes)
            ?.takeUnless { best -> state.models.any { it.modelId == best.modelId } }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.home_section_your_models), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onManageModels) { Text(stringResource(R.string.home_manage_models)) }
            }
            if (images != null) ModelKindSwitch(
                showImages, { showImages = it }, Modifier.padding(bottom = 6.dp), R.string.home_kind_text_short, R.string.home_kind_image_short
            )
            if (showImages && images != null) images()
            else {
                state.models.take(3).forEach { model ->
                    ModelRow(
                        model.modelId, model.displayName,
                        stringResource(R.string.home_setup_model_meta, Formatters.formatBytes(model.sizeBytes, resources), model.format.displayName),
                        R.string.nav_chat, download = false
                    ) { onNewChat(model.modelId) }
                }
                if (pick != null) ModelRow(
                    pick.modelId, stringResource(pick.displayNameRes),
                    stringResource(R.string.home_level_size, Formatters.formatBytes(pick.sizeBytes, resources), stringResource(R.string.image_badge_best)),
                    R.string.home_get_model, download = true
                ) { onOpenModel(pick.modelId) }
            }
            if (segments.modelsFraction + segments.otherFraction + segments.freeFraction > 0f) {
                Spacer(Modifier.height(8.dp))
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
                Spacer(Modifier.height(6.dp))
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

private fun HomeUiState.Dashboard.modelLabel(modelId: String): String =
    models.firstOrNull { it.modelId == modelId }?.displayName
        ?: modelId.substringAfterLast('/')
