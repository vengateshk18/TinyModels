package com.ai.tinymodels.feature.games

import com.ai.tinymodels.core.ads.RewardButton
import com.ai.tinymodels.core.ui.rememberHaptics
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.domain.games.C4Result
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.ConnectFourBoard
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.model.modelFileDisplayName

private val HumanDisc = Color(0xFFE53935)
private val ModelDisc = Color(0xFFFFC107)

@Composable
internal fun ConnectFourScreen(
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    onPlayAgain: () -> Unit,
    viewModel: ConnectFourViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val board = state.game
    GameScaffold(R.string.c4_name, state, onBack, viewModel::stopThinking,
        finished = board != null && board.result != C4Result.IN_PROGRESS,
        trailing = board?.let { stringResource(R.string.c4_moves, it.moves.length) }) {
        if (GameOpening(state, viewModel::reopen)) return@GameScaffold
        if (board == null) {
            var humanFirst by rememberSaveable { mutableStateOf(true) }
            var level by rememberSaveable { mutableStateOf(GameLevel.DEFAULT) }
            GameSetup(GameTile.CONNECT_FOUR, state, onBrowseModels, onRefreshFiles = viewModel::refreshFiles,
                onStart = { model -> model?.let { viewModel.start(it, humanFirst, level) } },
                optionsTitle = R.string.c4_who_starts) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ChoiceCards(
                        listOf(
                            SetupChoice(true, stringResource(R.string.c4_you_start)) { _ -> DiscIcon(HumanDisc) },
                            SetupChoice(false, stringResource(R.string.c4_model_starts)) { _ -> DiscIcon(ModelDisc) }
                        ),
                        selected = humanFirst, enabled = !state.busy
                    ) { humanFirst = it }
                    GameLevelPicker(level, enabled = !state.busy) { level = it }
                }
            }
            return@GameScaffold
        }
        val canPlay = state.work == null && state.modelReady && board.humanTurn && board.result == C4Result.IN_PROGRESS
        val bestMove = state.bestMove?.takeIf { canPlay }
        val status = when {
            board.result != C4Result.IN_PROGRESS -> stringResource(R.string.games_over)
            state.work == GameWork.THINKING && !state.queued -> stringResource(R.string.xo_thinking)
            state.work == GameWork.SAVING -> stringResource(R.string.xo_saving)
            state.work == GameWork.LOADING_MODEL -> stringResource(R.string.chat_loading_title)
            !state.modelReady -> stringResource(R.string.xo_model_needed)
            board.humanTurn -> stringResource(R.string.xo_your_turn)
            else -> stringResource(R.string.xo_model_turn)
        }
        val scene = connectFourScene(board, state.work == GameWork.THINKING && !state.queued, hint = bestMove != null)
        run {
            val panel: @Composable () -> Unit = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DiscTab(HumanDisc, stringResource(R.string.xo_you), board.humanTurn && board.result == C4Result.IN_PROGRESS,
                            Modifier.weight(.8f))
                        DiscTab(ModelDisc, (currentGameServer().file?.fileName?.takeIf { board.result == C4Result.IN_PROGRESS } ?: state.stored?.model?.fileName)?.modelFileDisplayName().orEmpty(),
                            !board.humanTurn && board.result == C4Result.IN_PROGRESS, Modifier.weight(1.2f))
                    }
                }
            }
            val actions: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModelSaysCard(state.modelSays)
                    AnimatedVisibility(state.note != null) {
                        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.xo_position_analysis), style = MaterialTheme.typography.titleSmall)
                                Text(state.note.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    GameRecovery(state, viewModel::retryModel, onBrowseModels, onBackup = viewModel::useBackupMove,
                        onRetry = viewModel::askAgain.takeIf { !board.humanTurn })
                    val outcome = when (board.result) {
                        C4Result.HUMAN_WIN -> GameOutcome.WIN
                        C4Result.MODEL_WIN -> GameOutcome.LOSS
                        C4Result.DRAW -> GameOutcome.DRAW
                        C4Result.IN_PROGRESS -> GameOutcome.IN_PROGRESS
                    }
                    GameResult(state.stored?.id, outcome, stringResource(when (outcome) {
                        GameOutcome.WIN -> R.string.xo_you_win
                        GameOutcome.DRAW -> R.string.xo_draw
                        else -> R.string.xo_model_wins
                    }), null, onPlayAgain)
                    when {
                        outcome != GameOutcome.IN_PROGRESS -> Unit
                        state.work == GameWork.THINKING && !state.queued -> OutlinedButton(viewModel::stopThinking, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.xo_stop))
                        }
                        canPlay -> if (bestMove == null) RewardButton(RewardUnit.BestMove, stringResource(R.string.riddles_hint), viewModel::showBestMove)
                        else {
                            BestMoveNote(stringResource(R.string.games_best_move_column, bestMove + 1))
                            // Advice from the model belongs to the hint, so it comes with an earned one.
                            OutlinedButton(viewModel::analyze, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                                Icon(Icons.Filled.AutoAwesome, null, Modifier.size(20.dp))
                                Text(stringResource(R.string.games_ask_why), Modifier.padding(start = 9.dp))
                            }
                        }
                    }
                }
            }
            AdaptiveGamePanes(
                primaryWeight = 1.2f,
                primary = { viewport ->
                    val grid = @Composable {
                        GameBoardFrame(viewport, BoardShape.Ratio(ConnectFourBoard.COLUMNS / (ConnectFourBoard.ROWS + .2f))) {
                            ConnectFourGrid(board, canPlay, bestMove, viewModel::drop)
                        }
                    }
                    if (viewport == null) {
                        panel()
                        GameStage(scene, beside = { GameStatus(status) }) { grid() }
                    } else grid()
                },
                secondary = { wide ->
                    if (wide) GameStage(scene, size = 80.dp, beside = { GameStatus(status) }) {
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) { Box(Modifier.padding(12.dp)) { panel() } }
                    }
                    actions()
                }
            )
        }
    }
}

@Composable
private fun DiscIcon(color: Color) {
    val bob = rememberInfiniteTransition(label = "Disc icon")
    val lift by bob.animateFloat(-3f, 3f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "Disc lift")
    Box(Modifier.size(30.dp).graphicsLayer { translationY = lift * density }.clip(CircleShape).background(color)
        .border(3.dp, Color.White.copy(alpha = .35f), CircleShape))
}

@Composable
private fun DiscTab(color: Color, name: String, active: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (active) color.copy(alpha = .18f) else colors.surfaceContainer, label = "Active disc")
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = fill,
        border = BorderStroke(1.dp, if (active) color else colors.outlineVariant)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(color))
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** The blue frame; tap any column to drop a disc. New discs fall from above and bounce. */
@Composable
internal fun ConnectFourGrid(board: ConnectFourBoard, canPlay: Boolean, bestMove: Int?, onDrop: (Int) -> Unit) {
    val haptics = rememberHaptics()
    val colors = MaterialTheme.colorScheme
    val frame = colors.primary
    val winning = board.winningCells.toSet()
    val glow = rememberInfiniteTransition(label = "Winning discs")
    val pulse by glow.animateFloat(1f, 1.14f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "Pulse")
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(ConnectFourBoard.COLUMNS / (ConnectFourBoard.ROWS + .2f))
        .clip(RoundedCornerShape(18.dp)).background(frame).padding(6.dp)) {
        val cell: Dp = minOf(maxWidth / ConnectFourBoard.COLUMNS, maxHeight / ConnectFourBoard.ROWS)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center) {
            repeat(ConnectFourBoard.COLUMNS) { column ->
                val open = canPlay && column in board.availableColumns
                val label = stringResource(R.string.c4_column, column + 1)
                Column(
                    Modifier.width(cell).fillMaxSize().clip(RoundedCornerShape(10.dp))
                        .then(if (column == bestMove) Modifier.background(colors.onPrimary.copy(alpha = .28f))
                            .border(2.dp, colors.onPrimary, RoundedCornerShape(10.dp)) else Modifier)
                        .clickable(enabled = open, onClickLabel = label) {
                            haptics.tick()
                            onDrop(column)
                        }
                        .semantics { contentDescription = label },
                    verticalArrangement = Arrangement.Center
                ) {
                    for (row in ConnectFourBoard.ROWS - 1 downTo 0) {
                        val owner = board.owner(column, row)
                        val isLast = board.lastMove == (column to row)
                        val win = (column to row) in winning
                        Box(Modifier.size(cell).padding(cell * .08f), contentAlignment = Alignment.Center) {
                            Box(Modifier.fillMaxSize().clip(CircleShape).background(colors.surface))
                            if (owner != null) {
                                Disc(
                                    color = if (owner) HumanDisc else ModelDisc,
                                    drop = if (isLast) (ConnectFourBoard.ROWS - row) * cell.value else 0f,
                                    key = "$column-$row-${board.moves.length.takeIf { isLast } ?: 0}",
                                    scale = if (win) pulse else 1f,
                                    highlight = win
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Disc(color: Color, drop: Float, key: String, scale: Float, highlight: Boolean) {
    val fall = remember(key) { Animatable(-drop) }
    LaunchedEffect(key) {
        fall.animateTo(0f, spring(dampingRatio = .45f, stiffness = Spring.StiffnessMediumLow))
    }
    Box(Modifier.fillMaxSize().offset(y = fall.value.dp).graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(CircleShape).background(color)
        .then(if (highlight) Modifier.border(3.dp, Color.White, CircleShape) else Modifier))
}
