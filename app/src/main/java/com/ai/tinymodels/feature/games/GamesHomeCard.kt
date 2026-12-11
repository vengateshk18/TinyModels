package com.ai.tinymodels.feature.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameStats
import com.ai.tinymodels.feature.home.StreakFlame
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class GamesHomeViewModel @Inject constructor(records: GameRecordSource) : ViewModel() {
    val stats = records.observeRecords()
        .map<_, GameStats?> { GameStats.from(it, LocalDate.now(), ZoneId.systemDefault()) }
        .catch { emit(GameStats()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Home card with the game streak flame and win rate; invites a first game when none were played. */
@Composable
internal fun GamesHomeCard(onOpen: () -> Unit, viewModel: GamesHomeViewModel = hiltViewModel()) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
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
                else FloatingTiles(Modifier.size(56.dp))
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

/** Game icons bobbing in turn, shown before the first game. */
@Composable
private fun FloatingTiles(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val float = rememberInfiniteTransition(label = "Home game icons")
    Box(modifier, contentAlignment = Alignment.Center) {
        listOf(GameTile.CONNECT_FOUR, GameTile.WORDS, GameTile.RIDDLES).forEachIndexed { index, tile ->
            val lift by float.animateFloat(-4f, 4f, infiniteRepeatable(tween(900 + index * 220, easing = FastOutSlowInEasing),
                RepeatMode.Reverse), label = "Icon lift $index")
            Icon(tile.icon, null, Modifier.size(24.dp).graphicsLayer {
                translationX = (index - 1) * 14f * density
                translationY = lift * density
            }, tint = listOf(colors.primary, colors.tertiary, colors.secondary)[index])
        }
    }
}
