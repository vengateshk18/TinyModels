package com.ai.tinymodels.feature.daily

import androidx.activity.compose.BackHandler
import com.ai.tinymodels.core.ads.rememberExitAd
import com.ai.tinymodels.core.ads.ExitBreak
import kotlinx.coroutines.delay
import com.ai.tinymodels.feature.games.TinyScene
import com.ai.tinymodels.feature.games.ResultDialog
import com.ai.tinymodels.feature.games.GameStatus
import com.ai.tinymodels.feature.games.GameStage
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.core.ads.RewardButton
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.GridOn
import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.feature.tiny.tinyMood
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.Tiny
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.common.DailyGameNotifier
import com.ai.tinymodels.domain.games.ConnectFourBoard
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.feature.games.AdaptiveGamePanes
import com.ai.tinymodels.feature.games.BestMoveNote
import com.ai.tinymodels.feature.games.BoardShape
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
    onOpenChess: () -> Unit,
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
        DailyGameNotifier.channel,
        onEnabled = { settingsViewModel.setChallengeReminderEnabled(true) },
        onBlocked = {
            scope.launch {
                val result = snackbar.showSnackbar(resources.getString(R.string.daily_permission),
                    resources.getString(R.string.discover_digest_open_settings), withDismissAction = true)
                if (result == SnackbarResult.ActionPerformed) openNotificationSettings(context, DailyGameNotifier.channel)
            }
        }
    )
    // Only a puzzle solved during this visit; looking at a solved one again is no break.
    var solvedNow by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.solved, state.message) { if (state.solved && state.message == ChallengeMessage.GOOD_MOVE) solvedNow = true }
    val leaveSolved = rememberExitAd(ExitBreak.SolvedPuzzle, "DailyChallenge ${state.day}".takeIf { solvedNow && state.solved })
    val leave = { leaveSolved(onBack) }
    BackHandler(enabled = solvedNow && state.solved, onBack = leave)
    val reminded = settings.challengeReminderEnabled && rememberCanPost(DailyGameNotifier.channel)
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
                    IconButton(leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) }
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
            val goal = pluralStringResource(R.plurals.daily_goal, puzzle.winIn, puzzle.winIn)
            val scene = puzzleScene(state.solved, state.message, state.hintColumn != null, state.progress.misses, state.animating)
            val status = @Composable { GameStatus(puzzleStatus(state.solved, state.message, stringResource(R.string.daily_your_move))) }
            val header = @Composable {
                PuzzleHeader(state.day, goal, stringResource(R.string.daily_rules), puzzle.winIn, puzzle.winIn - (state.round?.movesLeft ?: puzzle.winIn))
            }
            AdaptiveGamePanes(
                primaryWeight = 1.2f,
                primary = { viewport ->
                    val grid = @Composable {
                        Box(Modifier.graphicsLayer { translationX = shake.offset * density }) {
                            GameBoardFrame(viewport, BoardShape.Ratio(ConnectFourBoard.COLUMNS / (ConnectFourBoard.ROWS + .2f))) {
                                ConnectFourGrid(board, state.canPlay, state.hintColumn, viewModel::drop)
                            }
                        }
                    }
                    if (viewport == null) {
                        header()
                        GameStage(scene, beside = { status() }) { grid() }
                    } else grid()
                },
                secondary = { wide ->
                    if (wide) GameStage(scene, size = 76.dp, beside = { status() }) { header() }
                    if (state.solved) {
                        PuzzleSolved(state.day, justNow = state.message == ChallengeMessage.GOOD_MOVE, misses = state.progress.misses) {
                            sharePuzzle(context, R.string.daily_challenge_title, state.day, goal, state.progress.misses, state.streak)
                        }
                        Reminder(reminded, remind)
                        TodayRow(Icons.Filled.GridOn, stringResource(R.string.daily_chess_title), stringResource(R.string.daily_chess_body), onOpenChess)
                        PlayMoreCard(state.day, onPlayMore)
                    } else {
                        val column = state.hintColumn
                        if (column != null) BestMoveNote(stringResource(R.string.games_best_move_column, column + 1))
                        else RewardButton(RewardUnit.BestMove, stringResource(R.string.riddles_hint), viewModel::hint, enabled = state.canPlay)
                    }
                    RepairCard(state, viewModel::repairStreak)
                }
            )
        }
    }
}

/** The date, the goal and how many winning moves are left. */
@Composable
internal fun PuzzleHeader(day: LocalDate?, goal: String, rules: String, total: Int, done: Int) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().background(
            Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer)), RoundedCornerShape(24.dp)
        ).padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(day?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)).orEmpty(),
                style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer.copy(alpha = .8f))
            Text(goal,
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, letterSpacing = (-.5).sp,
                color = colors.onPrimaryContainer)
            Text(rules, style = MaterialTheme.typography.bodyMedium,
                color = colors.onPrimaryContainer)
            MoveDots(total, done)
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
internal fun puzzleStatus(solved: Boolean, message: ChallengeMessage?, yourMove: String): String = when {
    solved -> stringResource(R.string.games_over)
    message == ChallengeMessage.TRY_AGAIN -> stringResource(R.string.daily_try_again)
    message == ChallengeMessage.GOOD_MOVE -> stringResource(R.string.daily_good_move)
    else -> yourMove
}

/** Tiny is on your side here: it knows the answer and roots for you. */
internal fun puzzleScene(solved: Boolean, message: ChallengeMessage?, hint: Boolean, misses: Int, busy: Boolean): TinyScene = when {
    solved -> TinyScene(TinyMood.CHEER)
    hint -> TinyScene(TinyMood.POINTING, key = "hint")
    else -> TinyScene(
        rest = if (misses >= 3) TinyMood.WORRIED else TinyMood.CURIOUS, moment = message?.tinyMood, key = Triple(message, misses, busy), waiting = !busy
    )
}

/** The result opens in a dialog right after the last move. Later the page only says that today is done. */
@Composable
internal fun PuzzleSolved(day: LocalDate?, justNow: Boolean, misses: Int, onShare: () -> Unit) {
    var open by rememberSaveable(day.toString()) { mutableStateOf(false) }
    var announced by rememberSaveable(day.toString()) { mutableStateOf(false) }
    LaunchedEffect(justNow) {
        if (!justNow || announced) return@LaunchedEffect
        delay(1_100)
        announced = true
        open = true
    }
    val share = @Composable {
        OutlinedButton(onShare, Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
            Text(stringResource(R.string.daily_share), Modifier.padding(start = 9.dp))
        }
    }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.daily_tomorrow), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            share()
        }
    }
    if (open) ResultDialog(
        GameOutcome.WIN, stringResource(R.string.daily_solved),
        if (misses == 0) stringResource(R.string.daily_solved_first_try) else pluralStringResource(R.plurals.daily_solved_misses, misses, misses),
        onDismiss = { open = false }
    ) { share() }
}

@Composable
private fun Reminder(on: Boolean, onRemind: () -> Unit) {
    if (on) Text(stringResource(R.string.daily_reminder_on), Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
    else Button(onRemind, Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.NotificationsActive, null, Modifier.size(20.dp))
        Text(stringResource(R.string.daily_remind), Modifier.padding(start = 9.dp))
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
            RewardButton(RewardUnit.BestMove, stringResource(R.string.daily_repair_action), onRepaired, icon = Icons.Filled.LocalFireDepartment)
        }
    }
}

/** Plain text without the solution, so friends can still play it. */
internal fun sharePuzzle(context: Context, title: Int, day: LocalDate?, goal: String, misses: Int, streak: Int) {
    val resources = context.resources
    val text = buildString {
        appendLine("${resources.getString(title)} · ${day?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)).orEmpty()}")
        append(goal).append(" ✅")
        repeat(misses.coerceAtMost(MAX_SHARED_MISSES)) { append("❌") }
        appendLine()
        if (streak > 0) appendLine("🔥 " + resources.getQuantityString(R.plurals.games_streak_days, streak, streak))
        append(PLAY_LINK)
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, resources.getString(R.string.daily_share)))
}

private const val MAX_SHARED_MISSES = 5
private const val PLAY_LINK = "https://play.google.com/store/apps/details?id=com.ai.tinymodels"
