package com.ai.tinymodels.feature.games

import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.core.ads.RewardButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Shuffle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.core.ads.ExitBreak
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.ads.rememberExitAd
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoGame
import com.ai.tinymodels.domain.games.XoMark
import com.ai.tinymodels.domain.games.XoResult
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.feature.chat.components.ModelLoadingDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun XoScreen(
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    onPlayAgain: () -> Unit,
    viewModel: XoViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val game = state.game
    val loading = state.work == XoWork.LOADING_MODEL || state.work == XoWork.SAVING
    val finished = game != null && game.board.result != XoResult.IN_PROGRESS
    val leaveResult = rememberExitAd(ExitBreak.GameResult, game?.id.takeIf { finished })
    BackHandler(enabled = finished && !loading) { leaveResult(onBack) }
    BackHandler(enabled = loading) {}
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { GameScreenTitle(R.string.xo_game_name) },
                expandedHeight = 52.dp,
                windowInsets = gameTopBarInsets(),
                actions = {
                    if (game != null) Text(stringResource(R.string.xo_moves_played, game.board.moves.length),
                        Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                navigationIcon = {
                    IconButton(onClick = { leaveResult(onBack) }, enabled = !loading) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (state.queued) GameQueueNotice(viewModel::stopThinking)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                when {
                    game != null -> MatchContent(
                        game, state, onPlayAgain, onBrowseModels,
                        onCell = viewModel::humanMove,
                        onRetry = viewModel::askAgain,
                        onBackup = viewModel::useBackupMove,
                        onAnalyze = viewModel::analyze,
                        onStop = viewModel::stopThinking,
                        onBestMove = viewModel::showBestMove
                    )
                    state.work == XoWork.LOADING_GAME -> CircularProgressIndicator(Modifier.padding(20.dp))
                    state.error == XoError.HISTORY -> Box(Modifier.padding(20.dp)) {
                        GamesNotice(R.string.games_history_error, R.string.games_retry, viewModel::reopen, error = true)
                    }
                    else -> SetupContent(state, onBrowseModels, viewModel::refreshFiles, viewModel::start)
                }
            }
        }
    }
    state.modelProgress?.let { ModelLoadingDialog(it) }
}

@Composable
private fun SetupContent(
    state: XoState,
    onBrowseModels: () -> Unit,
    onRefreshFiles: () -> Unit,
    onStart: (XoSide, GameModelFile, GameLevel) -> Unit
) {
    var side by rememberSaveable { mutableStateOf(XoSide.X) }
    var level by rememberSaveable { mutableStateOf(GameLevel.DEFAULT) }
    val colors = MaterialTheme.colorScheme
    GameSetupLayout(
        tile = GameTile.XO,
        files = state.files,
        filesFailed = state.filesFailed,
        busy = state.work != null,
        error = state.error?.label,
        onBrowseModels = onBrowseModels,
        onRefreshFiles = onRefreshFiles,
        onStart = { model -> model?.let { onStart(side, it, level) } },
        rules = R.string.xo_you_open,
        optionsTitle = R.string.xo_choose_side
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ChoiceCards(
            listOf(
                SetupChoice(XoSide.X, "X") { _ -> MarkIcon(XoMark.X, Modifier.size(30.dp), colors.primary) },
                SetupChoice(XoSide.O, "O") { _ -> MarkIcon(XoMark.O, Modifier.size(30.dp), colors.tertiary) },
                SetupChoice(XoSide.RANDOM, stringResource(R.string.xo_random)) { ink ->
                    Icon(Icons.Filled.Shuffle, null, Modifier.size(30.dp), tint = ink)
                }
            ),
            selected = side,
            enabled = state.work == null
        ) { side = it }
        GameLevelPicker(level, enabled = state.work == null) { level = it }
        }
    }
}

@Composable
internal fun MatchContent(
    game: XoGame,
    state: XoState,
    onPlayAgain: () -> Unit,
    onBrowseModels: () -> Unit,
    onCell: (Int) -> Unit,
    onRetry: () -> Unit,
    onBackup: () -> Unit,
    onAnalyze: () -> Unit,
    onStop: () -> Unit,
    onBestMove: () -> Unit = {}
) {
    val board = game.board
    val canPlay = state.work == null && state.modelReady && board.humanTurn
    val actions: @Composable () -> Unit = {
        MatchActions(game, state, onPlayAgain, onBrowseModels, onRetry, onBackup, onAnalyze, onStop, onBestMove)
    }
    val thinking = !state.queued && (state.work == XoWork.MODEL_TURN || state.work == XoWork.ANALYZING)
    val scene = xoScene(board, thinking, hint = state.bestMove != null)
    val status = stringResource(when {
        board.result != XoResult.IN_PROGRESS -> R.string.games_over
        thinking -> R.string.xo_thinking
        state.work == XoWork.SAVING -> R.string.xo_saving
        state.work == XoWork.LOADING_MODEL -> R.string.chat_loading_title
        !state.modelReady -> R.string.xo_model_needed
        board.humanTurn -> R.string.xo_your_turn
        else -> R.string.xo_model_turn
    })
    AdaptiveGamePanes(
        stackedWidth = 460.dp,
        primaryWeight = 1.1f,
        primary = { viewport ->
            val court = @Composable {
                GameBoardFrame(viewport, maxWidth = 480.dp) {
                    XoCourt(board, canPlay, onCell, Modifier.fillMaxWidth(), bestMove = state.bestMove.takeIf { canPlay })
                }
            }
            if (viewport == null) {
                MatchPlayers(game)
                GameStage(scene, beside = { GameStatus(status) }) { court() }
            } else court()
        },
        secondary = { wide ->
            if (wide) GameStage(scene, size = 80.dp, beside = { GameStatus(status) }) {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) { Box(Modifier.padding(12.dp)) { MatchPlayers(game) } }
            }
            actions()
        }
    )
}

/** Who plays which mark, and how far the game has come. */
@Composable
private fun MatchPlayers(game: XoGame) {
    val colors = MaterialTheme.colorScheme
    val board = game.board
    val finished = board.result != XoResult.IN_PROGRESS
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerTab(board.humanMark, stringResource(R.string.xo_you), !finished && board.humanTurn, Modifier.weight(.75f))
            val server = currentGameServer()
            PlayerTab(board.humanMark.other, (server.file?.fileName?.takeUnless { finished } ?: game.model.fileName).modelFileDisplayName(),
                !finished && !board.humanTurn, Modifier.weight(1.25f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(9) { index ->
                val mark = if (index % 2 == 0) board.humanMark else board.humanMark.other
                val color by animateColorAsState(if (index >= board.moves.length) colors.outlineVariant
                    else if (mark == XoMark.X) colors.primary else colors.tertiary, label = "Move history")
                Spacer(Modifier.weight(1f).height(3.dp).background(color, CircleShape))
            }
        }
    }
}

@Composable
private fun PlayerTab(mark: XoMark, name: String, active: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val ink = if (mark == XoMark.X) colors.primary else colors.tertiary
    val fill by animateColorAsState(if (active) ink.copy(alpha = .13f) else colors.surfaceContainer, label = "Active player")
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = fill,
        border = BorderStroke(1.dp, if (active) ink.copy(alpha = .7f) else colors.outlineVariant)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(24.dp).semantics { contentDescription = mark.name }) {
                MarkIcon(mark, Modifier.fillMaxSize(), ink)
            }
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MatchActions(
    game: XoGame, state: XoState, onPlayAgain: () -> Unit, onBrowseModels: () -> Unit,
    onRetry: () -> Unit, onBackup: () -> Unit, onAnalyze: () -> Unit, onStop: () -> Unit,
    onBestMove: () -> Unit
) {
    val board = game.board
    state.error?.let { GamesNotice(it.label, error = true) }
    ModelSaysCard(state.modelSays)
    AnimatedVisibility(state.analysis != null) {
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.xo_position_analysis), style = MaterialTheme.typography.titleSmall)
                Text(state.analysis.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    when {
        board.result != XoResult.IN_PROGRESS -> GameResult(game.id, board.result.outcome, stringResource(board.result.label), null, onPlayAgain)
        state.work == XoWork.MODEL_TURN || state.work == XoWork.ANALYZING ->
            OutlinedButton(onStop, Modifier.fillMaxWidth()) { Text(stringResource(R.string.xo_stop)) }
        state.work != null -> Unit
        !state.modelReady || !board.humanTurn -> {
            Button(onRetry, Modifier.fillMaxWidth()) {
                Text(stringResource(if (board.humanTurn) R.string.games_retry else R.string.xo_ask_again))
            }
            if (state.canUseBackup) {
                OutlinedButton(onBackup, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.xo_backup_move))
                }
            }
            if (state.error == XoError.MISSING_MODEL) {
                OutlinedButton(onBrowseModels, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.games_browse_models))
                }
            }
        }
        else -> {
            val best = state.bestMove
            if (best == null) RewardButton(RewardUnit.BestMove, stringResource(R.string.riddles_hint), onBestMove)
            else {
                BestMoveNote(stringResource(R.string.games_best_move_cell, best + 1))
                // Advice from the model belongs to the hint, so it comes with an earned one.
                OutlinedButton(onAnalyze, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                    Icon(Icons.Filled.AutoAwesome, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(9.dp))
                    Text(stringResource(R.string.games_ask_why))
                }
            }
        }
    }
}

private val XoError.label: Int get() = when (this) {
    XoError.HISTORY -> R.string.games_history_error
    XoError.SAVE -> R.string.xo_save_failed
    XoError.SERVER_BUSY -> R.string.server_model_busy
    XoError.MISSING_MODEL -> R.string.xo_missing_model
    XoError.MODEL_LOAD -> R.string.xo_load_failed
    XoError.MODEL_MOVE -> R.string.xo_move_failed
    XoError.INVALID_MOVE -> R.string.xo_invalid_move
    XoError.ANALYSIS -> R.string.xo_analysis_failed
}

private val XoResult.outcome: GameOutcome get() = when (this) {
    XoResult.IN_PROGRESS -> GameOutcome.IN_PROGRESS
    XoResult.HUMAN_WIN -> GameOutcome.WIN
    XoResult.MODEL_WIN -> GameOutcome.LOSS
    XoResult.DRAW -> GameOutcome.DRAW
}
