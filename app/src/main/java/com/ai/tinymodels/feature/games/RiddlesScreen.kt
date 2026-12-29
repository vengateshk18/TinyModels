package com.ai.tinymodels.feature.games

import androidx.compose.foundation.layout.heightIn
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.ads.RewardButton
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.RiddleBank
import com.ai.tinymodels.domain.games.RiddleGame
import com.ai.tinymodels.domain.games.RiddleRoundState

@Composable
internal fun RiddlesScreen(
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    onPlayAgain: () -> Unit,
    viewModel: RiddlesViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val game = state.game
    GameScaffold(R.string.riddles_name, state, onBack, viewModel::stopThinking,
        finished = game != null && game.outcome != GameOutcome.IN_PROGRESS,
        trailing = game?.let { stringResource(R.string.riddles_round, it.index + 1, it.rounds.size) }) {
        if (GameOpening(state, viewModel::reopen)) return@GameScaffold
        if (game == null) {
            GameSetup(GameTile.RIDDLES, state, onBrowseModels, onRefreshFiles = viewModel::refreshFiles, onStart = { model -> model?.let(viewModel::start) }, rules = R.string.riddles_rules)
            return@GameScaffold
        }
        AdaptiveGamePanes(
            primary = { _ ->
                RoundDots(game)
                val writing = !state.queued && game.round.text.isBlank() && state.work == GameWork.THINKING
                GameStage(riddleScene(game, writing || state.work == GameWork.PREPARING), beside = {
                    GameStatus(when {
                        game.finished -> stringResource(R.string.games_over)
                        writing -> stringResource(R.string.riddles_writing)
                        game.round.state == RiddleRoundState.SOLVED -> stringResource(R.string.riddles_solved)
                        game.round.state == RiddleRoundState.MISSED -> stringResource(R.string.riddles_missed)
                        else -> stringResource(R.string.riddles_attempts, RiddleGame.ATTEMPTS - game.round.guesses.size)
                    })
                }) { AnimatedContent(game.index, label = "Riddle round", transitionSpec = {
                    (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it } + fadeOut())
                }) { index ->
                    val round = game.rounds[index]
                    RiddleCard(round.text, writing = !state.queued && round.text.isBlank() && state.work == GameWork.THINKING)
                } }
            },
            secondary = { _ ->
                GameRecovery(state, viewModel::retryModel, onBrowseModels)
                val round = game.round
                val answer = RiddleBank.riddles[round.riddle].answer
                AnimatedVisibility(round.hint != null, enter = expandVertically() + fadeIn()) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lightbulb, null, Modifier.size(18.dp))
                            Text(round.hint.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                when (round.state) {
                    RiddleRoundState.PLAYING -> if (round.text.isNotBlank()) GuessInput(
                        guesses = round.guesses,
                        busy = state.busy,
                        onGuess = viewModel::guess,
                        onHint = viewModel::hint.takeIf { round.hint == null },
                        onReveal = viewModel::reveal
                    )
                    else -> RoundResult(round.state == RiddleRoundState.SOLVED, answer)
                }
                if (game.finished) {
                    GameResult(state.stored?.id, game.outcome,
                        stringResource(R.string.riddles_score, game.solved, game.rounds.size),
                        stringResource(R.string.riddles_need, RiddleGame.WIN_SOLVES), onPlayAgain)
                } else if (round.state != RiddleRoundState.PLAYING) {
                    Button(viewModel::next, Modifier.fillMaxWidth(), enabled = !state.busy) {
                        Text(stringResource(R.string.riddles_next))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp).size(18.dp))
                    }
                }
            }
        )
    }
}

@Composable
private fun RoundDots(game: RiddleGame) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        game.rounds.forEachIndexed { index, round ->
            val color by animateColorAsState(when (round.state) {
                RiddleRoundState.SOLVED -> colors.primary
                RiddleRoundState.MISSED -> colors.error
                RiddleRoundState.PLAYING -> if (index == game.index) colors.tertiary else colors.outlineVariant
            }, label = "Round dot")
            val width by animateFloatAsState(if (index == game.index) 2f else 1f, label = "Round width")
            Box(Modifier.weight(width).height(6.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun RiddleCard(text: String, writing: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.inverseSurface, contentColor = colors.inverseOnSurface, shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("“", style = MaterialTheme.typography.displayMedium, color = colors.inversePrimary, fontWeight = FontWeight.Black)
            AnimatedContent(text.isBlank(), label = "Riddle text") { empty ->
                if (empty) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (writing) ThinkingWave()
                    Text(stringResource(R.string.riddles_writing), style = MaterialTheme.typography.titleMedium)
                } else Text(text, style = MaterialTheme.typography.titleLarge, fontStyle = FontStyle.Italic)
            }
        }
    }
}

@Composable
private fun GuessInput(
    guesses: List<String>,
    busy: Boolean,
    onGuess: (String) -> Unit,
    onHint: (() -> Unit)?,
    onReveal: () -> Unit
) {
    var text by rememberSaveable(guesses.size) { mutableStateOf("") }
    val shake = rememberShake()
    LaunchedEffect(guesses.size) { if (guesses.isNotEmpty()) shake.shake() }
    val send = { if (text.isNotBlank()) onGuess(text) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(60) },
            singleLine = true,
            enabled = !busy,
            label = { Text(stringResource(R.string.riddles_answer_label)) },
            trailingIcon = {
                IconButton(onClick = send, enabled = !busy && text.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.riddles_submit))
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { send() }),
            modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = shake.offset * density }
        )
        AnimatedVisibility(guesses.isNotEmpty()) {
            Text(stringResource(R.string.riddles_not_it, guesses.lastOrNull().orEmpty()),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        val reveal: @Composable (Modifier) -> Unit = {
            OutlinedButton(onReveal, it.heightIn(min = 50.dp), enabled = !busy) {
                Icon(Icons.Filled.Visibility, null, Modifier.size(18.dp))
                Text(stringResource(R.string.riddles_reveal), Modifier.padding(start = 6.dp))
            }
        }
        if (onHint == null) reveal(Modifier.fillMaxWidth())
        else ButtonPair({ RewardButton(RewardUnit.WordHint, stringResource(R.string.riddles_hint), onHint, it, enabled = !busy) }, reveal)
    }
}

@Composable
private fun RoundResult(solved: Boolean, answer: String) {
    val colors = MaterialTheme.colorScheme
    Box {
        Surface(color = if (solved) colors.primaryContainer else colors.surfaceContainerHigh, shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()) {
            PopIn(solved) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (solved) Icon(Icons.Filled.CheckCircle, null, tint = colors.primary)
                    Column {
                        Text(stringResource(if (solved) R.string.riddles_solved else R.string.riddles_missed),
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.riddles_answer_was, answer), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (solved) Confetti(Modifier.matchParentSize(), pieces = 24)
    }
}
