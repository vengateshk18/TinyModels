package com.ai.tinymodels.feature.daily

import com.ai.tinymodels.core.ui.rememberDecorLoop
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Abc
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.daily.DailyPuzzle

/** Today's puzzle at the top of Games and on Home; turns into a calm "done" card once solved. */
@Composable
internal fun DailyChallengeCard(onOpen: () -> Unit, viewModel: DailyChallengeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    ChallengeSummary(state, onOpen)
}

@Composable
internal fun WordOfTheDayRow(onOpen: () -> Unit) = TodayRow(Icons.Filled.Abc, stringResource(R.string.daily_word_title),
    stringResource(R.string.daily_word_body), onOpen)

@Composable
private fun ChallengeSummary(state: ChallengeUi, onOpen: () -> Unit) {
    val puzzle = state.puzzle ?: return
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val fill = if (state.solved) listOf(colors.surfaceContainer, colors.surfaceContainer)
        else listOf(colors.primaryContainer, colors.tertiaryContainer)
    val ink = if (state.solved) colors.onSurface else colors.onPrimaryContainer
    Card(onOpen, Modifier.fillMaxWidth(), shape = shape, colors = CardDefaults.cardColors(containerColor = Color.Transparent)) {
        Row(Modifier.fillMaxWidth().background(Brush.linearGradient(fill), shape).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MiniBoard(Modifier.size(64.dp), playing = !state.solved)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.daily_challenge_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.labelLarge, color = if (state.solved) colors.primary else ink)
                Text(
                    if (state.solved) stringResource(R.string.daily_card_done)
                    else pluralStringResource(R.plurals.daily_goal, puzzle.winIn, puzzle.winIn),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = ink
                )
                if (state.streak > 0) StreakPill(state.streak)
                else Text(stringResource(R.string.daily_card_body), style = MaterialTheme.typography.bodySmall, color = ink)
            }
            if (state.solved) Icon(Icons.Filled.CheckCircle, null, tint = colors.primary)
            else Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = ink)
        }
    }
}

/** A tiny board whose winning disc keeps dropping in. Decorative, so it has no description. */
@Composable
private fun MiniBoard(modifier: Modifier, playing: Boolean) {
    val colors = MaterialTheme.colorScheme
    val drop by rememberDecorLoop(2_000, easing = FastOutSlowInEasing)
    Canvas(modifier) {
        drawRoundRect(colors.primary, cornerRadius = CornerRadius(size.width * .2f))
        val pitch = size.width / 4.4f
        val start = Offset(pitch * .7f, pitch * .7f)
        for (row in 0 until 4) for (column in 0 until 4) {
            val at = start + Offset(column * pitch, row * pitch)
            val color = when {
                column == 2 && row > 0 -> RED
                row == 3 && column == 1 || row == 3 && column == 3 || row == 2 && column == 3 -> YELLOW
                else -> colors.surface
            }
            drawCircle(color, pitch * .38f, at)
        }
        val target = start + Offset(2 * pitch, 0f)
        val fall = if (playing) (drop * 1.6f).coerceAtMost(1f) else 1f
        drawCircle(RED, pitch * .38f, target.copy(y = target.y * fall - pitch * .5f * (1f - fall)))
    }
}

private val RED = Color(0xFFE53935)
private val YELLOW = Color(0xFFFFC107)

@Preview(widthDp = 380)
@Composable
private fun ChallengeSummaryPreview() = TinyModelsTheme(dynamicColor = false) {
    val day = java.time.LocalDate.of(2026, 12, 24)
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val open = ChallengeUi(day = day, puzzle = DailyPuzzle("22630221645650", 2), streak = 5)
        ChallengeSummary(open) {}
        ChallengeSummary(open.copy(progress = open.progress.solved(day))) {}
    }
}
