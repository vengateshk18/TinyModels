package com.ai.tinymodels.feature.daily

import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.feature.tiny.tinyMood
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.Tiny
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Abc
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.RewardAdButton
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.common.DailyChallengeNotifier
import com.ai.tinymodels.domain.games.ConnectFourBoard
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.feature.games.AdaptiveGamePanes
import com.ai.tinymodels.feature.games.BestMoveNote
import com.ai.tinymodels.feature.games.BoardShape
import com.ai.tinymodels.feature.games.Confetti
import com.ai.tinymodels.feature.games.ConnectFourGrid
import com.ai.tinymodels.feature.games.GameBoardFrame
import com.ai.tinymodels.feature.games.rememberShake
import com.ai.tinymodels.feature.home.StreakFlame
import com.ai.tinymodels.feature.settings.SettingsViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/** One Connect Four puzzle a day. It needs no model and no internet, so anyone can play right away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyChallengeScreen(
    onBack: () -> Unit,
    onPlayMore: (GameKind) -> Unit,
    viewModel: DailyChallengeViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val remind = rememberDailyOptIn(
        DailyChallengeNotifier.channel,
        onEnabled = { settingsViewModel.setChallengeReminderEnabled(true) },
        onBlocked = {
            scope.launch {
                val result = snackbar.showSnackbar(resources.getString(R.string.daily_permission),
                    resources.getString(R.string.discover_digest_open_settings), withDismissAction = true)
                if (result == SnackbarResult.ActionPerformed) openNotificationSettings(context, DailyChallengeNotifier.channel)
            }
        }
    )
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.daily_challenge_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) }
                },
                actions = { StreakPill(state.streak, Modifier.padding(end = 16.dp)) }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val puzzle = state.puzzle
            val board = state.board
            if (puzzle == null || board == null) {
                CircularProgressIndicator(Modifier.padding(48.dp))
                return@Box
            }
            val shake = rememberShake()
            val haptics = rememberHaptics()
            LaunchedEffect(state.progress.misses) {
                if (state.message == ChallengeMessage.TRY_AGAIN) {
                    haptics.wrong()
                    shake.shake()
                }
            }
            LaunchedEffect(state.solved) { if (state.solved && state.message == ChallengeMessage.GOOD_MOVE) haptics.success() }
            AdaptiveGamePanes(
                primaryWeight = 1.2f,
                primary = { viewport ->
                    if (viewport == null) PuzzleHeader(state)
                    Box(Modifier.graphicsLayer { translationX = shake.offset * density }) {
                        GameBoardFrame(viewport, BoardShape.Ratio(ConnectFourBoard.COLUMNS / (ConnectFourBoard.ROWS + .2f))) {
                            ConnectFourGrid(board, state.canPlay, state.hintColumn, viewModel::drop)
                        }
                    }
                },
                secondary = { wide ->
                    if (wide) PuzzleHeader(state)
                    MessageLine(state)
                    if (state.solved) {
                        SolvedCard(state, reminderOn = settings.challengeReminderEnabled, onRemind = remind,
                            onShare = { shareResult(context, state) })
                        PlayMoreCard(state.day, onPlayMore)
                    } else {
                        Hint(state, viewModel::hint, viewModel::earnedHint)
                    }
                    RepairCard(state, viewModel::repairStreak)
                }
            )
        }
    }
}

/** The date, the goal and how many winning moves are left. */
@Composable
private fun PuzzleHeader(state: ChallengeUi) {
    val colors = MaterialTheme.colorScheme
    val puzzle = state.puzzle ?: return
    Box(
        Modifier.fillMaxWidth().background(
            Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer)), RoundedCornerShape(24.dp)
        ).padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(state.day?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)).orEmpty(),
                style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer.copy(alpha = .8f))
            Text(pluralStringResource(R.plurals.daily_goal, puzzle.winIn, puzzle.winIn),
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, letterSpacing = (-.5).sp,
                color = colors.onPrimaryContainer)
            Text(stringResource(R.string.daily_rules), style = MaterialTheme.typography.bodyMedium,
                color = colors.onPrimaryContainer)
            MoveDots(total = puzzle.winIn, done = puzzle.winIn - (state.round?.movesLeft ?: puzzle.winIn))
        }
    }
}

@Composable
private fun MoveDots(total: Int, done: Int) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { index ->
            Surface(Modifier.size(width = 28.dp, height = 8.dp), shape = CircleShape,
                color = if (index < done) colors.primary else colors.onPrimaryContainer.copy(alpha = .22f)) {}
        }
    }
}

@Composable
internal fun StreakPill(days: Int, modifier: Modifier = Modifier) {
    if (days <= 0) return
    val colors = MaterialTheme.colorScheme
    Surface(modifier, color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer, shape = CircleShape) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StreakFlame(Modifier.size(18.dp))
            Text(pluralStringResource(R.plurals.games_streak_days, days, days), style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MessageLine(state: ChallengeUi) {
    val text = when {
        state.solved -> null
        state.message == ChallengeMessage.TRY_AGAIN -> stringResource(R.string.daily_try_again)
        state.message == ChallengeMessage.GOOD_MOVE -> stringResource(R.string.daily_good_move)
        else -> stringResource(R.string.daily_your_move)
    }
    AnimatedContent(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, label = "Challenge message",
        transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }) {
        if (it != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Tiny(state.message.tinyMood, Modifier.size(52.dp), headOnly = true)
            Text(it, Modifier.weight(1f, fill = false).padding(start = 8.dp), textAlign = TextAlign.Start,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = if (state.message == ChallengeMessage.TRY_AGAIN) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun Hint(state: ChallengeUi, onHint: () -> Unit, onEarned: () -> Unit) {
    val column = state.hintColumn
    when {
        column != null -> BestMoveNote(stringResource(R.string.games_best_move_column, column + 1))
        !state.canPlay -> Unit
        state.freeHint -> FilledTonalButton(onHint, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Icon(Icons.Filled.Lightbulb, null, Modifier.size(20.dp))
            Text(stringResource(R.string.daily_hint_free), Modifier.padding(start = 9.dp))
        }
        else -> RewardAdButton(RewardUnit.BestMove, stringResource(R.string.daily_hint_more),
            stringResource(R.string.games_best_move_body), onEarned)
    }
}

@Composable
private fun SolvedCard(state: ChallengeUi, reminderOn: Boolean, onRemind: () -> Unit, onShare: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Tiny(TinyMood.CHEER, Modifier.size(132.dp))
                Text(stringResource(R.string.daily_solved), style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                Text(
                    if (state.progress.misses == 0) stringResource(R.string.daily_solved_first_try)
                    else pluralStringResource(R.plurals.daily_solved_misses, state.progress.misses, state.progress.misses),
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
                )
                Text(stringResource(R.string.daily_tomorrow), style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center)
                AnimatedVisibility(!reminderOn, exit = fadeOut()) {
                    Button(onRemind, Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.NotificationsActive, null, Modifier.size(20.dp))
                        Text(stringResource(R.string.daily_remind), Modifier.padding(start = 9.dp))
                    }
                }
                AnimatedVisibility(reminderOn, enter = fadeIn() + expandVertically()) {
                    Text(stringResource(R.string.daily_reminder_on), style = MaterialTheme.typography.labelLarge,
                        color = colors.primary, textAlign = TextAlign.Center)
                }
                OutlinedButton(onShare, Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.daily_share), Modifier.padding(start = 9.dp))
                }
            }
        }
        if (state.message == ChallengeMessage.GOOD_MOVE) Confetti(Modifier.matchParentSize())
    }
}

/** Something else to play today: papers on Sunday, the word of the day otherwise. */
@Composable
private fun PlayMoreCard(day: LocalDate?, onPlayMore: (GameKind) -> Unit) {
    val quiz = day?.dayOfWeek == DayOfWeek.SUNDAY
    TodayRow(
        icon = if (quiz) Icons.Filled.Quiz else Icons.Filled.Abc,
        title = stringResource(if (quiz) R.string.quiz_name else R.string.daily_word_title),
        body = stringResource(if (quiz) R.string.quiz_description else R.string.daily_word_body)
    ) { onPlayMore(if (quiz) GameKind.PAPER_QUIZ else GameKind.WORDS) }
}

@Composable
internal fun TodayRow(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(Modifier.size(44.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer,
                shape = RoundedCornerShape(14.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(26.dp)) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = colors.primary)
        }
    }
}

@Composable
private fun RepairCard(state: ChallengeUi, onRepaired: () -> Unit) {
    if (state.repairable == null || state.streakToSave < 2) return
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(pluralStringResource(R.plurals.daily_repair_title, state.streakToSave, state.streakToSave),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.daily_repair_body), style = MaterialTheme.typography.bodySmall)
            RewardAdButton(RewardUnit.BestMove, stringResource(R.string.daily_repair_action),
                stringResource(R.string.daily_repair_reward), onRepaired)
        }
    }
}

/** Plain text without the solution, so friends can still play it. */
private fun shareResult(context: Context, state: ChallengeUi) {
    val puzzle = state.puzzle ?: return
    val date = state.day?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)).orEmpty()
    val resources = context.resources
    val text = buildString {
        appendLine("${resources.getString(R.string.daily_challenge_title)} · $date")
        append(resources.getQuantityString(R.plurals.daily_goal, puzzle.winIn, puzzle.winIn)).append(" ✅")
        repeat(state.progress.misses.coerceAtMost(MAX_SHARED_MISSES)) { append("❌") }
        appendLine()
        if (state.streak > 0) appendLine("🔥 " + resources.getQuantityString(R.plurals.games_streak_days, state.streak, state.streak))
        append(PLAY_LINK)
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, resources.getString(R.string.daily_share)))
}

private const val MAX_SHARED_MISSES = 5
private const val PLAY_LINK = "https://play.google.com/store/apps/details?id=com.ai.tinymodels"
