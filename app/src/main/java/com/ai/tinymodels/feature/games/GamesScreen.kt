package com.ai.tinymodels.feature.games

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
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
import androidx.compose.ui.semantics.Role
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
import com.ai.tinymodels.feature.daily.DailyChallengeCard
import com.ai.tinymodels.feature.daily.WordOfTheDayRow
import com.ai.tinymodels.feature.home.StreakFlame
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GamesScreen(
    onPlay: (GameKind) -> Unit,
    onOpenGame: (GameRecord) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenChallenge: () -> Unit = {},
    onOpenWord: () -> Unit = {},
    viewModel: GamesViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Keep the pending delete across rotation by id; the record itself is looked up in the current history.
    var deleteTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    val deleteTarget = deleteTargetId?.let { id -> state.history?.firstOrNull { it.id == id } }
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.games_title)) },
                actions = { com.ai.tinymodels.feature.settings.SettingsGearButton(onOpenSettings) }
            )
        },
        contentWindowInsets = safeInsets
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val columns = if (maxWidth >= 600.dp) 3 else 2
            LazyColumn(
                Modifier.widthIn(max = 920.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "challenge") { DailyChallengeCard(onOpenChallenge) }
                item(key = "word") { WordOfTheDayRow(onOpenWord) }
                item(key = "stats") { StatsCard(state.stats) }
                item(key = "play-title") { SectionTitle(R.string.games_play_title) }
                // The first game gets a card of its own; the other six fill whole rows in two or three columns.
                item(key = "featured") {
                    val played = state.stats.perKind[GameKind.CHESS] ?: 0
                    GamePoster(GameTile.CHESS, Modifier.clickable(role = Role.Button) { onPlay(GameKind.CHESS) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.inversePrimary)
                            Text(if (played > 0) pluralStringResource(R.plurals.games_played, played, played) else stringResource(R.string.games_play),
                                color = MaterialTheme.colorScheme.inversePrimary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                items(GameTile.entries.drop(1).chunked(columns), key = { row -> "row-" + row.first().name }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { tile ->
                            GameTileCard(tile, state.stats.perKind[tile.kind] ?: 0, GameTile.entries.indexOf(tile),
                                Modifier.weight(1f)) { onPlay(tile.kind) }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                item(key = "native-ad") { NativeAdSlot(AdPlacement.GamesList, verticalSpacing = 8.dp) }
                item(key = "history-title") { SectionTitle(R.string.games_history) }
                if (state.deleteFailed) item(key = "delete-failed") { GamesNotice(R.string.games_delete_failed, error = true) }
                when {
                    state.historyFailed -> item(key = "history-error") {
                        GamesNotice(R.string.games_history_error, R.string.games_retry, viewModel::refresh, error = true)
                    }
                    state.history == null -> item(key = "history-loading") {
                        Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                    state.history.isNullOrEmpty() -> item(key = "history-empty") { GamesNotice(R.string.games_empty) }
                    else -> items(state.history.orEmpty(), key = { it.id }) { record ->
                        GameHistoryRow(record, onClick = { onOpenGame(record) }, onDelete = { deleteTargetId = record.id },
                            deleteEnabled = !state.deleting, modifier = Modifier.animateItem())
                    }
                }
            }
        }
    }
    deleteTarget?.let { record ->
        AlertDialog(
            onDismissRequest = { deleteTargetId = null },
            title = { Text(stringResource(R.string.games_delete_title)) },
            text = { Text(stringResource(R.string.games_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTargetId = null
                    viewModel.delete(record)
                }) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteTargetId = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

@Composable
private fun SectionTitle(text: Int) {
    Text(stringResource(text), Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

/** Win rate ring, record and streaks; expands to per-model records. */
@Composable
private fun StatsCard(stats: GameStats) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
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
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RecordPill(R.string.games_stat_wins, stats.wins, colors.primaryContainer, colors.onPrimaryContainer)
                        RecordPill(R.string.games_stat_losses, stats.losses, colors.errorContainer, colors.onErrorContainer)
                        RecordPill(R.string.games_stat_draws, stats.draws, colors.secondaryContainer, colors.onSecondaryContainer)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            AnimatedVisibility(stats.played > 0 && !stats.playedToday && stats.dayStreak > 0) {
                Text(stringResource(R.string.games_keep_streak), style = MaterialTheme.typography.bodySmall,
                    color = colors.tertiary)
            }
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
    val label = stringResource(R.string.games_win_rate, winRate)
    Box(modifier.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val arc = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(colors.surfaceVariant, -90f, 360f, false, topLeft, arc, style = Stroke(stroke))
            drawArc(colors.primary, -90f, 360f * sweep.value, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (hasGames) "${(sweep.value * 100).toInt()}%" else "–", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black)
            Text(stringResource(R.string.games_win_rate_short), style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant)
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
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AnimatedVisibility(flame) { StreakFlame(Modifier.size(18.dp)) }
                AnimatedContent(value, label = "Streak value") {
                    Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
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
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$winRate%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.primary)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(colors.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(width.value.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(colors.primary))
        }
        Text(summary, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

/** A game card that rises in with a stagger and squashes slightly while pressed. */
@Composable
private fun GameTileCard(tile: GameTile, played: Int, index: Int, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme, tile) { scheme.gameTileColors(tile) }
    val preview = LocalInspectionMode.current
    val appear = remember { Animatable(if (preview) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay(index * 60L)
        appear.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) .95f else 1f, label = "Tile press")
    val shape = CutCornerShape(topEnd = 18.dp, bottomStart = 8.dp)
    Box(modifier.graphicsLayer {
        alpha = appear.value.coerceIn(0f, 1f)
        translationY = (1f - appear.value) * 40f * density
        scaleX = press
        scaleY = press
    }.clip(shape).background(colors.surface)
        .then(colors.border?.let { Modifier.border(1.dp, it, shape) } ?: Modifier)
        .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onClick)) {
        Icon(tile.icon, null, Modifier.align(Alignment.TopEnd).padding(10.dp).size(44.dp).clipToBounds(),
            tint = colors.icon)
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 52.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(tile.title), color = colors.title, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black, letterSpacing = (-.3).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(tile.description), color = colors.description,
                style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
                minLines = 3)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(16.dp), tint = colors.action)
                Text(
                    if (played > 0) pluralStringResource(R.plurals.games_played, played, played) else stringResource(R.string.games_play),
                    color = colors.action, style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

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
    Card(onClick = onClick, modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = colors.surface, shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.outlineVariant)) {
                Icon(tile.icon, null, Modifier.padding(10.dp).size(28.dp), tint = colors.primary)
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(tile.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    if (record.model == NoGameModel) stringResource(R.string.games_no_model)
                    else record.model.fileName.modelFileDisplayName(),
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnimatedContent(record.outcome, label = "History outcome") { outcome ->
                        OutcomeBadge(outcome)
                    }
                    Text(Formatters.formatRelativeTime(record.updatedAt, resources), style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant)
                }
            }
            IconButton(onClick = onDelete, enabled = deleteEnabled) {
                Icon(Icons.Filled.DeleteOutline, stringResource(R.string.games_delete_title))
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

@Preview(widthDp = 412, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LightGameTilesPreview() = GameTilesPreview(ThemeMode.LIGHT)

@Preview(widthDp = 412, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun DarkGameTilesPreview() = GameTilesPreview(ThemeMode.DARK)

@Composable
private fun GameTilesPreview(theme: ThemeMode) {
    TinyModelsTheme(themeMode = theme, dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GameTile.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { tile ->
                            GameTileCard(tile, if (tile == GameTile.XO) 7 else 0, tile.ordinal, Modifier.weight(1f)) {}
                        }
                    }
                }
            }
        }
    }
}
