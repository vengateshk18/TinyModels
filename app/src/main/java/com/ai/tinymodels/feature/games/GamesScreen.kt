package com.ai.tinymodels.feature.games

import com.ai.tinymodels.core.ads.TopAd
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ScrollState
import com.ai.tinymodels.feature.daily.DailyChessViewModel
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.feature.daily.DailyChallengeViewModel
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.AdPlacement
import com.ai.tinymodels.core.ads.NativeAdSlot
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.GameStats
import com.ai.tinymodels.domain.games.NoGameModel
import com.ai.tinymodels.domain.games.XoResult
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.feature.home.StreakFlame
import kotlinx.coroutines.delay

/** Games is a launchpad. Full records and history belong to GameActivityScreen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GamesScreen(
    onPlay: (GameKind) -> Unit,
    onOpenActivity: (GameActivityTab) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenChallenge: () -> Unit = {},
    onOpenChess: () -> Unit = {},
    onOpenWord: () -> Unit = {},
    viewModel: GamesViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.games_title)) },
                actions = { com.ai.tinymodels.feature.settings.SettingsGearButton(onOpenSettings) },
                windowInsets = gameTopBarInsets())
        },
        contentWindowInsets = safeInsets
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter) {
            val width = maxWidth.value.coerceAtMost(GameHubLayout.MaxWidth)
            val scale = LocalDensity.current.fontScale
            val columns = GameHubLayout.columns(width, scale)
            val split = GameHubLayout.splitHeader(width, scale)
            val listState = rememberLazyListState()
            LazyColumn(
                Modifier.widthIn(max = GameHubLayout.MaxWidth.dp).fillMaxSize(), state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "hero-record") {
                    if (split) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            GamesHero()
                            TopAd(AdPlacement.GamesList)
                        }
                        RecordSummary(state, onOpenActivity, Modifier.weight(1f))
                    } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        GamesHero()
                        TopAd(AdPlacement.GamesList)
                        RecordSummary(state, onOpenActivity)
                    }
                }
                item(key = "daily-title") { SectionTitle(R.string.games_today_challenges) }
                item(key = "daily") { DailyRow(width, scale, onOpenChess, onOpenChallenge, onOpenWord) }
                item(key = "play-title") { SectionTitle(R.string.games_pick_game) }
                // On compact phones Paper Quiz spans the final row; wider windows fit the entire
                // catalog into balanced rows without a featured game using space twice.
                val tiles = GameTile.entries
                val rows = tiles.chunked(columns)
                items(rows, key = { row -> "row-" + row.first().name }) { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (row.size == 1) {
                            val tile = row.single()
                            GameTileCard(tile, state.stats.perKind[tile.kind] ?: 0,
                                Modifier.weight(1f), compact = columns > 1) { onPlay(tile.kind) }
                        } else {
                            row.forEach { tile ->
                                GameTileCard(tile, state.stats.perKind[tile.kind] ?: 0,
                                    Modifier.weight(1f).fillMaxHeight()) { onPlay(tile.kind) }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                item(key = "native-ad") { NativeAdSlot(AdPlacement.GamesList, verticalSpacing = 8.dp) }
            }
        }
    }
}

@Composable
private fun GamesHero(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        color = c.primaryContainer, contentColor = c.onPrimaryContainer) {
        Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
            lerp(c.primaryContainer, c.surface, .25f), c.primaryContainer)))
            .padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.games_play_with_tiny), style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.games_hero_body), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black)
            }
            Box(Modifier.size(112.dp).clearAndSetSemantics {}, contentAlignment = Alignment.CenterEnd) {
                Tiny(TinyMood.HAPPY, Modifier.size(100.dp).align(Alignment.TopEnd))
                ChessPoster(Modifier.size(48.dp).align(Alignment.BottomStart))
            }
        }
    }
}

@Composable
internal fun RecordSummary(state: GamesState, onOpenActivity: (GameActivityTab) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val stats = state.stats
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = c.surfaceContainer)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.games_stats_title), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            if (state.historyFailed && state.history == null) {
                Text(stringResource(R.string.games_history_error), style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant)
            } else if (state.history == null) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(28.dp))
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    WinRateRing(stats.winRate, stats.played > 0, Modifier.size(84.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(pluralStringResource(R.plurals.games_played, stats.played, stats.played),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        StreakTile(stringResource(R.string.games_day_streak),
                            pluralStringResource(R.plurals.games_days, stats.dayStreak, stats.dayStreak),
                            stats.dayStreak > 0, Modifier.fillMaxWidth())
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val split = maxWidth.value / LocalDensity.current.fontScale >= 260f
                if (split) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecordLink(R.string.games_stats_tab, Icons.Filled.BarChart, Modifier.weight(1f)) { onOpenActivity(GameActivityTab.STATS) }
                    RecordLink(R.string.games_history_tab, Icons.Filled.History, Modifier.weight(1f)) { onOpenActivity(GameActivityTab.HISTORY) }
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecordLink(R.string.games_stats_tab, Icons.Filled.BarChart, Modifier.fillMaxWidth()) { onOpenActivity(GameActivityTab.STATS) }
                    RecordLink(R.string.games_history_tab, Icons.Filled.History, Modifier.fillMaxWidth()) { onOpenActivity(GameActivityTab.HISTORY) }
                }
            }
        }
    }
}

@Composable
private fun RecordLink(label: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(onClick, modifier, shape = RoundedCornerShape(14.dp), color = c.surfaceContainerHigh,
        contentColor = c.onSurface) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(22.dp), tint = c.primary)
            Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold)
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = c.primary)
        }
    }
}

/** The three daily games side by side. Where they do not all fit, the row scrolls and a bar below shows how far. */
@Composable
private fun DailyRow(width: Float, fontScale: Float, onOpenChess: () -> Unit, onOpenChallenge: () -> Unit, onOpenWord: () -> Unit) {
    val scroll = rememberScrollState()
    val card = Modifier.width(GameHubLayout.dailyCardWidth(width, fontScale).dp).fillMaxHeight()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(scroll).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GameHubLayout.Gap.dp)) {
            GamesChessPuzzleCard(onOpenChess, card)
            GamesDailyCard(onOpenChallenge, card)
            GamesWordCard(onOpenWord, card)
        }
        RowScrollbar(scroll)
    }
}

/** Only shows the position: the row itself is what gets swiped. */
@Composable
private fun RowScrollbar(scroll: ScrollState) {
    if (scroll.maxValue == 0 || scroll.maxValue == Int.MAX_VALUE) return
    val c = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
        val corner = CornerRadius(size.height / 2)
        val thumb = size.width * scroll.viewportSize / (scroll.viewportSize + scroll.maxValue).toFloat()
        val part = scroll.value / scroll.maxValue.toFloat()
        val at = (size.width - thumb) * if (layoutDirection == LayoutDirection.Rtl) 1 - part else part
        drawRoundRect(c.surfaceContainerHighest, cornerRadius = corner)
        drawRoundRect(c.primary, Offset(at, 0f), Size(thumb, size.height), corner)
    }
}

/** Low on purpose: the picture stands beside the text. */
@Composable
private fun DailyCard(title: String, body: String, done: Boolean, color: Color, ink: Color, modifier: Modifier, onClick: () -> Unit, art: @Composable () -> Unit) {
    Surface(onClick, modifier, shape = RoundedCornerShape(18.dp), color = color, contentColor = ink) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(width = 60.dp, height = 48.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) { art() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(body, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(if (done) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun GamesChessPuzzleCard(onClick: () -> Unit, modifier: Modifier, vm: DailyChessViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(vm) { vm.refresh(); onPauseOrDispose { } }
    val c = MaterialTheme.colorScheme
    val puzzle = state.puzzle
    val body = when {
        state.solved -> stringResource(R.string.daily_card_done)
        puzzle != null -> pluralStringResource(R.plurals.daily_chess_goal, puzzle.mateIn, puzzle.mateIn)
        else -> stringResource(R.string.daily_chess_body)
    }
    DailyCard(stringResource(R.string.daily_chess_title), body, state.solved, c.secondaryContainer, c.onSecondaryContainer, modifier, onClick) { ChessPoster(Modifier.size(48.dp)) }
}

@Composable
private fun GamesDailyCard(onClick: () -> Unit, modifier: Modifier, vm: DailyChallengeViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(vm) { vm.refresh(); onPauseOrDispose { } }
    val c = MaterialTheme.colorScheme
    val puzzle = state.puzzle
    val body = when {
        state.solved -> stringResource(R.string.daily_card_done)
        puzzle != null -> pluralStringResource(R.plurals.daily_goal, puzzle.winIn, puzzle.winIn)
        else -> stringResource(R.string.home_tile_challenge_body)
    }
    DailyCard(stringResource(R.string.c4_name), body, state.solved, c.tertiaryContainer, c.onTertiaryContainer, modifier, onClick) {
        GameIllustration(GameTile.CONNECT_FOUR, Modifier.size(48.dp))
    }
}

@Composable
private fun GamesWordCard(onClick: () -> Unit, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    DailyCard(stringResource(R.string.daily_word_title), stringResource(R.string.daily_word_body), false, c.primaryContainer, c.onPrimaryContainer, modifier, onClick) {
        WordArtwork(Modifier.size(60.dp, 38.dp))
    }
}

/** Full-screen destination, accessible directly on either tab from the record summary. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameActivityScreen(
    initialTab: GameActivityTab,
    onBack: () -> Unit,
    onOpenGame: (GameRecord) -> Unit,
    viewModel: GamesViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    var filter by rememberSaveable { mutableStateOf(GameHistoryFilter.ALL) }
    var deleteTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    val deleteTarget = deleteTargetId?.let { key -> state.history?.firstOrNull { it.historyKey() == key } }
    val holder = rememberSaveableStateHolder()
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.games_activity_title)) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
                windowInsets = gameTopBarInsets())
        }, contentWindowInsets = safeInsets
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter) {
            val wide = GameHubLayout.splitStats(maxWidth.value, LocalDensity.current.fontScale)
            Column(Modifier.widthIn(max = GameHubLayout.MaxWidth.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    GameActivityTab.entries.forEachIndexed { index, item ->
                        SegmentedButton(item == tab, { tab = item }, SegmentedButtonDefaults.itemShape(index, GameActivityTab.entries.size)) {
                            Text(stringResource(if (item == GameActivityTab.STATS) R.string.games_stats_tab else R.string.games_history_tab))
                        }
                    }
                }
                holder.SaveableStateProvider(tab.route) {
                    when (tab) {
                        GameActivityTab.STATS -> GameStatsContent(state, wide, viewModel::refresh)
                        GameActivityTab.HISTORY -> GameHistoryContent(state, filter, { filter = it }, onOpenGame,
                            { deleteTargetId = it.historyKey() }, viewModel::refresh)
                    }
                }
            }
        }
    }
    deleteTarget?.let { record ->
        AlertDialog(onDismissRequest = { deleteTargetId = null },
            title = { Text(stringResource(R.string.games_delete_title)) },
            text = { Text(stringResource(R.string.games_delete_body)) },
            confirmButton = {
                TextButton(onClick = { deleteTargetId = null; viewModel.delete(record) }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteTargetId = null }) { Text(stringResource(R.string.common_cancel)) } })
    }
}

@Composable
internal fun GameStatsContent(state: GamesState, wide: Boolean, onRetry: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "ad") { TopAd(AdPlacement.GameActivity) }
        if (state.historyFailed) item { GamesNotice(R.string.games_history_error, R.string.games_retry, onRetry, true) }
        if (state.history == null && !state.historyFailed) item {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        if (state.history != null) {
            item {
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.weight(1f)) { StatsCard(state.stats) }
                    Box(Modifier.weight(1f)) { GameCountsCard(state.stats) }
                } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatsCard(state.stats)
                    GameCountsCard(state.stats)
                }
            }
            if (state.stats.perModel.isNotEmpty()) item(key = "models") { ModelRecordCard(state.stats) }
        }
    }
}

@Composable
private fun GameCountsCard(stats: GameStats) {
    val c = MaterialTheme.colorScheme
    val kinds = GameTile.entries.sortedByDescending { stats.perKind[it.kind] ?: 0 }
    val max = (stats.perKind.values.maxOrNull() ?: 0).coerceAtLeast(1)
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = c.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.games_counts_title), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            kinds.forEach { tile ->
                val count = stats.perKind[tile.kind] ?: 0
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(tile.icon, null, Modifier.size(28.dp), tint = c.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(stringResource(tile.title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(c.surfaceVariant)) {
                            Box(Modifier.fillMaxWidth(count.toFloat() / max).fillMaxHeight()
                                .clip(CircleShape).background(c.primary))
                        }
                    }
                    Text(count.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameHistoryContent(
    state: GamesState, filter: GameHistoryFilter, onFilter: (GameHistoryFilter) -> Unit,
    onOpenGame: (GameRecord) -> Unit, onDelete: (GameRecord) -> Unit, onRetry: () -> Unit
) {
    val records = state.history
    val displayed = filter.select(records.orEmpty())
    val ongoing = displayed.filter { it.outcome == GameOutcome.IN_PROGRESS }
    val finished = displayed.filter { it.outcome != GameOutcome.IN_PROGRESS }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "filters") {
            Column {
            TopAd(AdPlacement.GameActivity, gap = 8.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameHistoryFilter.entries.forEach { item ->
                    FilterChip(selected = filter == item, onClick = { onFilter(item) }, label = {
                        Text(stringResource(when (item) {
                            GameHistoryFilter.ALL -> R.string.games_filter_all
                            GameHistoryFilter.IN_PROGRESS -> R.string.games_in_progress
                            GameHistoryFilter.FINISHED -> R.string.games_filter_finished
                        }))
                    })
                }
            }
            }
        }
        if (state.deleteFailed) item(key = "delete-failed") { GamesNotice(R.string.games_delete_failed, error = true) }
        if (state.historyFailed) item(key = "history-error") {
            GamesNotice(R.string.games_history_error, R.string.games_retry, onRetry, error = true)
        }
        if (records == null && !state.historyFailed) item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        if (records != null && displayed.isEmpty()) item(key = "empty") { GamesNotice(R.string.games_history_empty) }
        if (ongoing.isNotEmpty()) {
            item(key = "ongoing-title") { SectionTitle(R.string.games_in_progress) }
            items(ongoing, key = { it.historyKey() }) { record ->
                GameHistoryRow(record, { onOpenGame(record) }, { onDelete(record) }, !state.deleting, Modifier.animateItem())
            }
        }
        if (finished.isNotEmpty()) {
            item(key = "finished-title") { SectionTitle(R.string.games_filter_finished) }
            items(finished, key = { it.historyKey() }) { record ->
                GameHistoryRow(record, { onOpenGame(record) }, { onDelete(record) }, !state.deleting, Modifier.animateItem())
            }
        }
    }
}

@Composable
private fun SectionTitle(text: Int) {
    Text(stringResource(text), Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

/** Overall win rate, record and streaks. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsCard(stats: GameStats) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                WinRateRing(stats.winRate, stats.played > 0, Modifier.size(92.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.games_stats_title), style = MaterialTheme.typography.labelLarge,
                        color = colors.primary, modifier = Modifier.semantics { heading() })
                    val played by animateIntAsState(stats.played, tween(900), label = "Played")
                    Text(pluralStringResource(R.plurals.games_played, played, played),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        RecordPill(R.string.games_stat_wins, stats.wins, colors.primaryContainer, colors.onPrimaryContainer)
                        RecordPill(R.string.games_stat_losses, stats.losses, colors.errorContainer, colors.onErrorContainer)
                        RecordPill(R.string.games_stat_draws, stats.draws, colors.secondaryContainer, colors.onSecondaryContainer)
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val perRow = if (maxWidth.value / LocalDensity.current.fontScale >= 275f) 3 else 1
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = perRow) {
                StreakTile(
                    label = stringResource(R.string.games_day_streak),
                    value = pluralStringResource(R.plurals.games_days, stats.dayStreak, stats.dayStreak),
                    flame = stats.dayStreak > 0,
                    modifier = Modifier.weight(1f)
                )
                StreakTile(
                    label = stringResource(R.string.games_best_streak),
                    value = pluralStringResource(R.plurals.games_days, stats.bestDayStreak, stats.bestDayStreak),
                    flame = false,
                    modifier = Modifier.weight(1f)
                )
                StreakTile(
                    label = stringResource(R.string.games_win_streak),
                    value = stats.winStreak.toString(),
                    flame = stats.winStreak >= 3,
                    modifier = Modifier.weight(1f)
                )
                }
            }
            AnimatedVisibility(stats.played > 0 && !stats.playedToday && stats.dayStreak > 0) {
                Text(stringResource(R.string.games_keep_streak), style = MaterialTheme.typography.bodySmall,
                    color = colors.tertiary)
            }

        }
    }
}

/** Separate expandable model breakdown, so totals and per-game activity stay readable. */
@Composable
private fun ModelRecordCard(stats: GameStats) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (stats.perModel.isNotEmpty()) {
                Surface(onClick = { expanded = !expanded }, shape = RoundedCornerShape(12.dp), color = colors.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.games_by_model), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                    }
                }
                AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        stats.perModel.forEachIndexed { index, record ->
                            ModelBar(
                                name = if (record.model == NoGameModel) stringResource(R.string.games_no_model)
                                    else record.model.fileName.modelFileDisplayName(),
                                winRate = record.winRate,
                                summary = stringResource(R.string.games_record, record.wins, record.losses, record.draws),
                                delay = index * 70
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WinRateRing(winRate: Int, hasGames: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(winRate) { sweep.animateTo(winRate / 100f, tween(1_100, easing = FastOutSlowInEasing)) }
    val label = if (hasGames) stringResource(R.string.games_win_rate, winRate)
        else pluralStringResource(R.plurals.games_played, 0, 0)
    Box(modifier.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val arc = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(colors.surfaceVariant, -90f, 360f, false, topLeft, arc, style = Stroke(stroke))
            drawArc(colors.primary, -90f, 360f * sweep.value, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(Modifier.fillMaxWidth(.70f).clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(if (hasGames) "$winRate%" else "–", style = MaterialTheme.typography.titleMedium.copy(
                color = colors.onSurface, fontWeight = FontWeight.Black, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 20.sp))
            BasicText(stringResource(R.string.games_win_rate_short), style = MaterialTheme.typography.labelSmall.copy(
                color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                maxLines = 2, autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp))
        }
    }
}

@Composable
private fun RecordPill(label: Int, value: Int, color: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color) {
    val shown by animateIntAsState(value, tween(900), label = "Record")
    Surface(color = color, contentColor = content, shape = RoundedCornerShape(10.dp)) {
        Text(stringResource(label, shown), Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StreakTile(label: String, value: String, flame: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, color = if (flame) colors.tertiaryContainer else colors.surfaceContainerHigh,
        contentColor = if (flame) colors.onTertiaryContainer else colors.onSurface, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AnimatedVisibility(flame) { StreakFlame(Modifier.size(18.dp)) }
                AnimatedContent(value, label = "Streak value") {
                    Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ModelBar(name: String, winRate: Int, summary: String, delay: Int) {
    val colors = MaterialTheme.colorScheme
    val width = remember { Animatable(0f) }
    LaunchedEffect(winRate) {
        delay(delay.toLong())
        width.animateTo(winRate / 100f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("$winRate%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.primary)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(colors.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(width.value.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(colors.primary))
        }
        Text(summary, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

/** Calm native artwork; the whole tile is a single accessible play action. */
@Composable
private fun GameTileCard(tile: GameTile, played: Int, modifier: Modifier, compact: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme, tile) { scheme.gameTileColors(tile) }
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(20.dp),
        color = colors.surface, contentColor = colors.title,
        border = colors.border?.let { BorderStroke(1.dp, it) }) {
        if (compact) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GameIllustration(tile, Modifier.size(90.dp).clearAndSetSemantics {})
                TileCopy(tile, played, colors, Modifier.weight(1f))
            }
        } else Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GameIllustration(tile, Modifier.size(116.dp, 80.dp).align(Alignment.CenterHorizontally).clearAndSetSemantics {})
            TileCopy(tile, played, colors, Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
private fun TileCopy(tile: GameTile, played: Int, colors: GameTileColors, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(stringResource(tile.title), color = colors.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
        Text(stringResource(tile.description), color = colors.description, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (played > 0) pluralStringResource(R.plurals.games_played, played, played) else stringResource(R.string.games_play),
                Modifier.weight(1f), color = colors.action, style = MaterialTheme.typography.labelMedium)
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.padding(7.dp).size(17.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameHistoryRow(
    record: GameRecord,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    deleteEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val resources = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val tile = GameTile.of(record.kind)
    val active = record.outcome == GameOutcome.IN_PROGRESS
    Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val inline = maxWidth.value / LocalDensity.current.fontScale >= 350f
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, end = 4.dp, bottom = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(color = colors.surface, shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant)) {
                        Icon(tile.icon, null, Modifier.padding(8.dp).size(26.dp), tint = colors.primary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(tile.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(if (record.model == NoGameModel) stringResource(R.string.games_no_model)
                            else record.model.fileName.modelFileDisplayName(),
                            style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutcomeBadge(record.outcome)
                            Text(Formatters.formatRelativeTime(record.updatedAt, resources), style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant)
                        }
                    }
                    if (active && inline) TextButton(onClick = onClick) { Text(stringResource(R.string.common_resume)) }
                    IconButton(onClick = onDelete, enabled = deleteEnabled) {
                        Icon(Icons.Filled.DeleteOutline, stringResource(R.string.games_delete_title))
                    }
                }
                if (active && !inline) TextButton(onClick = onClick, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.common_resume))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 6.dp).size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun OutcomeBadge(outcome: GameOutcome) {
    val colors = MaterialTheme.colorScheme
    val (fill, ink) = when (outcome) {
        GameOutcome.WIN -> colors.primaryContainer to colors.onPrimaryContainer
        GameOutcome.LOSS -> colors.errorContainer to colors.onErrorContainer
        GameOutcome.DRAW -> colors.secondaryContainer to colors.onSecondaryContainer
        GameOutcome.IN_PROGRESS -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Surface(color = fill, contentColor = ink, shape = RoundedCornerShape(6.dp)) {
        Text(stringResource(outcome.label), Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

internal val GameOutcome.label: Int
    get() = when (this) {
        GameOutcome.IN_PROGRESS -> R.string.games_in_progress
        GameOutcome.WIN -> R.string.games_outcome_win
        GameOutcome.LOSS -> R.string.games_outcome_loss
        GameOutcome.DRAW -> R.string.xo_draw
    }

private val PosterShape = CutCornerShape(topEnd = 24.dp, bottomStart = 12.dp)

@Composable
internal fun PosterPanel(title: Int, description: Int, playable: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().clip(PosterShape).background(colors.inverseSurface)) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            XoPoster(Modifier.fillMaxHeight().fillMaxWidth(.42f).clipToBounds())
        }
        Column(Modifier.fillMaxWidth(.61f).padding(start = 18.dp, top = 18.dp, end = 6.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), color = colors.inverseOnSurface,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black,
                letterSpacing = (-1).sp)
            Text(stringResource(description), color = colors.inverseOnSurface,
                style = MaterialTheme.typography.bodyMedium)
            if (playable) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp), tint = colors.inversePrimary)
                Text(stringResource(R.string.xo_start), color = colors.inversePrimary,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun GamesNotice(message: Int, action: Int? = null, onAction: () -> Unit = {}, error: Boolean = false) {
    Surface(
        Modifier.fillMaxWidth(),
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (error) Icons.Filled.ErrorOutline else Icons.Filled.GridView, null, Modifier.size(20.dp))
                Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
            }
            if (action != null) Button(onClick = onAction) { Text(stringResource(action)) }
        }
    }
}

internal val XoResult.label: Int get() = when (this) {
    XoResult.IN_PROGRESS -> R.string.games_in_progress
    XoResult.HUMAN_WIN -> R.string.xo_you_win
    XoResult.MODEL_WIN -> R.string.xo_model_wins
    XoResult.DRAW -> R.string.xo_draw
}

@Preview(widthDp = 412, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun LightGameTilesPreview() = GameTilesPreview(ThemeMode.LIGHT)

@Preview(widthDp = 412, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DarkGameTilesPreview() = GameTilesPreview(ThemeMode.DARK)

@Preview(widthDp = 780, heightDp = 380, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(widthDp = 1100, heightDp = 740, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun WideGameHubPreview() = TinyModelsTheme(dynamicColor = false) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GamesHero(Modifier.weight(1f))
            RecordSummary(GamesState(history = emptyList(), stats = GameStats(played = 10, wins = 4, losses = 3,
                draws = 3, winRate = 40, dayStreak = 1, bestDayStreak = 2)), {}, Modifier.weight(1f))
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GameTile.entries.take(3).forEach { GameTileCard(it, 0, Modifier.weight(1f).fillMaxHeight()) {} }
        }
    }
}

@Composable
private fun GameTilesPreview(theme: ThemeMode) {
    TinyModelsTheme(themeMode = theme, dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GameTile.entries.chunked(2).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { tile ->
                            GameTileCard(tile, if (tile == GameTile.XO) 7 else 0, Modifier.weight(1f)) {}
                        }
                    }
                }
            }
        }
    }
}
