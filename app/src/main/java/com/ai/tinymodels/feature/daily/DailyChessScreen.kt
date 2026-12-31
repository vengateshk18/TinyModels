package com.ai.tinymodels.feature.daily

import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import com.ai.tinymodels.core.ads.rememberExitAd
import com.ai.tinymodels.core.ads.ExitBreak
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.RewardButton
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.feature.games.AdaptiveGamePanes
import com.ai.tinymodels.feature.games.BestMoveNote
import com.ai.tinymodels.feature.games.ChessBoard
import com.ai.tinymodels.feature.games.GameBoardFrame
import com.ai.tinymodels.feature.games.GameStage
import com.ai.tinymodels.feature.games.GameStatus
import com.ai.tinymodels.feature.games.PromotionDialog
import com.ai.tinymodels.feature.games.gameTopBarInsets
import com.ai.tinymodels.feature.games.rememberShake

/** One "checkmate in a few moves" puzzle a day. No model, no internet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyChessScreen(onBack: () -> Unit, onOpenChallenge: () -> Unit, viewModel: DailyChessViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Only a puzzle solved during this visit; looking at a solved one again is no break.
    var solvedNow by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.solved, state.message) { if (state.solved && state.message == ChallengeMessage.GOOD_MOVE) solvedNow = true }
    val leaveSolved = rememberExitAd(ExitBreak.SolvedPuzzle, "DailyChess ${state.day}".takeIf { solvedNow && state.solved })
    val leave = { leaveSolved(onBack) }
    BackHandler(enabled = solvedNow && state.solved, onBack = leave)
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.daily_chess_title), fontWeight = FontWeight.Bold) },
                windowInsets = gameTopBarInsets(),
                navigationIcon = { IconButton(leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) } },
                actions = { StreakPill(state.streak, Modifier.padding(end = 16.dp)) }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val puzzle = state.puzzle
            val game = state.game
            if (puzzle == null || game == null) {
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
            val goal = pluralStringResource(R.plurals.daily_chess_goal, puzzle.mateIn, puzzle.mateIn)
            val scene = puzzleScene(state.solved, state.message, state.board.hint != null, state.progress.misses, state.animating)
            val status = @Composable { GameStatus(puzzleStatus(state.solved, state.message, stringResource(R.string.xo_your_turn))) }
            val header = @Composable {
                PuzzleHeader(
                    state.day, goal, stringResource(if (game.humanWhite) R.string.daily_chess_white else R.string.daily_chess_black),
                    total = puzzle.mateIn, done = puzzle.mateIn - (state.round?.movesLeft ?: puzzle.mateIn)
                )
            }
            AdaptiveGamePanes(
                stackedWidth = 640.dp,
                primaryWeight = 1.15f,
                primary = { viewport ->
                    val board = @Composable {
                        Box(Modifier.graphicsLayer { translationX = shake.offset * density }) {
                            GameBoardFrame(viewport, maxWidth = 620.dp) {
                                ChessBoard(game, state.board, state.canPlay, whiteBelow = game.humanWhite, onMove = viewModel::move)
                            }
                        }
                    }
                    if (viewport == null) {
                        header()
                        GameStage(scene, beside = { status() }) { board() }
                    } else board()
                },
                secondary = { wide ->
                    if (wide) GameStage(scene, size = 76.dp, beside = { status() }) { header() }
                    if (state.solved) {
                        PuzzleSolved(state.day, justNow = state.message == ChallengeMessage.GOOD_MOVE, misses = state.progress.misses) {
                            sharePuzzle(context, R.string.daily_chess_title, state.day, goal, state.progress.misses, state.streak)
                        }
                        TodayRow(Icons.Filled.Extension, stringResource(R.string.daily_challenge_title), stringResource(R.string.daily_card_body), onOpenChallenge)
                    } else {
                        val hint = state.board.hint
                        if (hint != null) BestMoveNote(stringResource(R.string.chess_best_move, game.position.san(hint)))
                        else RewardButton(RewardUnit.BestMove, stringResource(R.string.riddles_hint), viewModel::hint, enabled = state.canPlay)
                    }
                }
            )
            if (state.board.promoting != null) PromotionDialog(game.humanWhite, viewModel::promote)
        }
    }
}
