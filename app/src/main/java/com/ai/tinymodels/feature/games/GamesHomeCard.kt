package com.ai.tinymodels.feature.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameStats
import com.ai.tinymodels.domain.games.XoMark
import com.ai.tinymodels.feature.home.StreakFlame
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class GamesHomeViewModel @Inject constructor(
    records: GameRecordSource,
    challenge: DailyChallengeSource
) : ViewModel() {
    val stats = combine<_, _, GameStats?>(records.observeRecords(), challenge.progress) { history, progress ->
        GameStats.from(history, LocalDate.now(), ZoneId.systemDefault(), progress.activeDays)
    }
        .catch { emit(GameStats()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Home card with the game streak flame and win rate; invites a first game when none were played. */
@Composable
internal fun GamesHomeCard(onOpen: () -> Unit, viewModel: GamesHomeViewModel = hiltViewModel()) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    GameSummary(stats, onOpen)
}

@Composable
private fun GameSummary(stats: GameStats?, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(stats != null, enter = fadeIn() + expandVertically()) {
        val current = stats ?: GameStats()
        Card(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (current.played > 0) MiniRing(current.winRate, Modifier.size(56.dp))
                else FirstGameBoard(Modifier.size(56.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.games_title), style = MaterialTheme.typography.labelLarge, color = colors.primary,
                        modifier = Modifier.semantics { heading() })
                    Text(
                        if (current.played > 0) pluralStringResource(R.plurals.games_played, current.played, current.played)
                        else stringResource(R.string.games_home_invite),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                    )
                    if (current.dayStreak > 0) {
                        Surface(color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer,
                            shape = RoundedCornerShape(10.dp)) {
                            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                StreakFlame(Modifier.size(16.dp))
                                Text(pluralStringResource(R.plurals.games_streak_days, current.dayStreak, current.dayStreak),
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else {
                        Text(stringResource(R.string.games_home_subtitle), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = colors.primary)
            }
        }
    }
}

@Composable
private fun MiniRing(winRate: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(winRate) { sweep.animateTo(winRate / 100f, tween(1_000, easing = FastOutSlowInEasing)) }
    val shown by animateIntAsState(winRate, tween(1_000), label = "Home win rate")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 6.dp.toPx()
            val arc = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(colors.surfaceVariant, -90f, 360f, false, topLeft, arc, style = Stroke(stroke))
            drawArc(colors.primary, -90f, 360f * sweep.value, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Text("$shown%", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
    }
}

/** Play once as the card scrolls into view. Compose's duration scale snaps to the win at 0x. */
@Composable
private fun FirstGameBoard(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val end = FirstGameMotion.durationMs.toFloat()
    val preview = LocalInspectionMode.current
    val clock = remember { Animatable(if (preview) end else 0f) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        // Home is a scrolling Column: the card may be composed long before the user sees it.
        if (visible && clock.value < end) {
            clock.animateTo(end, tween((end - clock.value).toInt(), easing = LinearEasing))
        }
    }

    Canvas(modifier.onVisibilityChanged(minFractionVisible = .75f) { visible = it }) {
        val time = clock.value
        val pitch = size.minDimension / 3f
        FirstGameMotion.board.cells.forEachIndexed { index, mark ->
            val at = center + Offset(index % 3 - 1f, index / 3 - 1f) * pitch
            val win = FirstGameMotion.highlight(index, time)
            // Flip each winning tile once, staggered along the diagonal.
            val turn = 1f - 2f * win
            val lit = turn <= 0f
            val side = pitch * .86f
            scale(scaleX = abs(turn), scaleY = 1f + .1f * (1f - abs(turn)), pivot = at) {
                drawRoundRect(
                    color = if (lit) colors.primary else colors.surfaceContainerHighest,
                    topLeft = at - Offset(side, side) / 2f,
                    size = Size(side, side),
                    cornerRadius = CornerRadius(side * .28f)
                )
                if (mark != null) {
                    val ink = when {
                        lit -> colors.onPrimary
                        mark == XoMark.O -> colors.tertiary
                        else -> colors.primary
                    }
                    drawMark(mark, at, side * .64f, ink, FirstGameMotion.ink(index, time))
                }
            }
        }
    }
}

@Preview(widthDp = 350, name = "First game")
@Composable
private fun FirstGamePreview() {
    TinyModelsTheme(dynamicColor = false) { GameSummary(GameStats(), onOpen = {}) }
}

@Preview(widthDp = 350, name = "First game, dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FirstGameDarkPreview() {
    TinyModelsTheme(dynamicColor = false) { GameSummary(GameStats(), onOpen = {}) }
}

@Preview(widthDp = 280, locale = "de", fontScale = 1.5f)
@Composable
private fun FirstGameNarrowPreview() {
    TinyModelsTheme(dynamicColor = false) { GameSummary(GameStats(), onOpen = {}) }
}
