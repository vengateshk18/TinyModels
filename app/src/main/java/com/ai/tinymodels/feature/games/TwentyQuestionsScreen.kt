package com.ai.tinymodels.feature.games

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.heightIn
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.ads.RewardButton
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Flag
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.TwentyAnswer
import com.ai.tinymodels.domain.games.TwentyCategory
import com.ai.tinymodels.domain.games.TwentyQuestions
import com.ai.tinymodels.domain.games.TwentySecrets
import com.ai.tinymodels.domain.games.TwentyTurn

@Composable
internal fun TwentyQuestionsScreen(
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    onPlayAgain: () -> Unit,
    viewModel: TwentyQuestionsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val game = state.game
    GameScaffold(R.string.twenty_name, state, onBack, viewModel::stopThinking,
        finished = game != null && game.outcome != GameOutcome.IN_PROGRESS) {
        if (GameOpening(state, viewModel::reopen)) return@GameScaffold
        if (game == null) {
            GameSetup(GameTile.TWENTY_QUESTIONS, state, onBrowseModels, onRefreshFiles = viewModel::refreshFiles, onStart = { model -> model?.let(viewModel::start) }, rules = R.string.twenty_rules)
            return@GameScaffold
        }
        val secret = TwentySecrets.secrets[game.secret]
        AdaptiveGamePanes(
            primaryWeight = 1.25f,
            // Keep the newest question and answer in view as the transcript grows.
            primaryFollow = game.turns.size to (state.work == GameWork.THINKING && !state.queued),
            primary = { _ ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    QuestionsLeftRing(game.questionsLeft, Modifier.size(72.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.twenty_thinking_of, stringResource(secret.category.label)),
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.twenty_ask_hint), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                game.turns.forEachIndexed { index, turn -> TurnBubble(index, turn) }
                AnimatedVisibility(state.work == GameWork.THINKING && !state.queued) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThinkingWave()
                        Text(stringResource(R.string.xo_thinking), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            secondary = { _ ->
                GameRecovery(state, viewModel::retryModel, onBrowseModels)
                val thinking = state.work == GameWork.THINKING && !state.queued
                val playing = game.outcome == GameOutcome.IN_PROGRESS
                // Next to the question, so Tiny stays in view however long the talk gets.
                GameStage(twentyScene(game, thinking), size = 80.dp, beside = {
                    GameStatus(stringResource(when { !playing -> R.string.games_over; thinking -> R.string.xo_thinking; else -> R.string.xo_your_turn }))
                }) {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (game.hints > 0) Text(game.letters, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                            if (playing) {
                                QuestionInput(state.busy, viewModel::ask)
                                val giveUp: @Composable (Modifier) -> Unit = {
                                    OutlinedButton(viewModel::giveUp, it.heightIn(min = 50.dp), enabled = !state.busy) {
                                        Icon(Icons.Filled.Flag, null, Modifier.size(18.dp))
                                        Text(stringResource(R.string.twenty_give_up), Modifier.padding(start = 8.dp))
                                    }
                                }
                                if (!game.canHint) giveUp(Modifier.fillMaxWidth())
                                else ButtonPair({ RewardButton(RewardUnit.WordHint, stringResource(R.string.riddles_hint), viewModel::hint, it, enabled = !state.busy) }, giveUp)
                            } else GameResult(state.stored?.id, game.outcome,
                                stringResource(if (game.outcome == GameOutcome.WIN) R.string.twenty_won else R.string.twenty_lost),
                                stringResource(R.string.twenty_answer, secret.name), onPlayAgain)
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun QuestionsLeftRing(left: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val sweep = remember { Animatable(1f) }
    LaunchedEffect(left) { sweep.animateTo(left / TwentyQuestions.MAX_QUESTIONS.toFloat(), tween(600)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx()
            val arc = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(colors.surfaceVariant, -90f, 360f, false, topLeft, arc, style = Stroke(stroke))
            drawArc(if (left <= 5) colors.error else colors.tertiary, -90f, 360f * sweep.value, false, topLeft, arc,
                style = Stroke(stroke, cap = StrokeCap.Round))
        }
        AnimatedContent(left, label = "Questions left") {
            Text(it.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun TurnBubble(index: Int, turn: TwentyTurn) {
    val colors = MaterialTheme.colorScheme
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(320)) }
    Column(Modifier.fillMaxWidth().graphicsLayer {
        alpha = appear.value
        translationY = (1f - appear.value) * 18f * density
    }, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Text("${index + 1}. ${turn.question}", Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            PopIn("${index}-${turn.answer}") {
                val (fill, ink) = when (turn.answer) {
                    TwentyAnswer.YES -> colors.primary to colors.onPrimary
                    TwentyAnswer.NO -> colors.error to colors.onError
                    else -> colors.secondary to colors.onSecondary
                }
                Surface(color = fill, contentColor = ink, shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)) {
                    Text(stringResource(if (turn.guessed) R.string.twenty_correct else turn.answer.label),
                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun QuestionInput(busy: Boolean, onAsk: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val send = {
        if (text.isNotBlank() && !busy) {
            onAsk(text)
            text = ""
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.replace('\n', ' ').take(200) },
        singleLine = true,
        enabled = !busy,
        label = { Text(stringResource(R.string.twenty_question_label)) },
        placeholder = { Text(stringResource(R.string.twenty_question_example)) },
        trailingIcon = {
            IconButton(onClick = send, enabled = !busy && text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.twenty_ask))
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { send() }),
        modifier = Modifier.fillMaxWidth()
    )
}

private val TwentyAnswer.label: Int
    get() = when (this) {
        TwentyAnswer.YES -> R.string.twenty_yes
        TwentyAnswer.NO -> R.string.twenty_no
        TwentyAnswer.SOMETIMES -> R.string.twenty_sometimes
        TwentyAnswer.UNKNOWN -> R.string.twenty_unsure
    }

private val TwentyCategory.label: Int
    get() = when (this) {
        TwentyCategory.ANIMAL -> R.string.twenty_category_animal
        TwentyCategory.FOOD -> R.string.twenty_category_food
        TwentyCategory.OBJECT -> R.string.twenty_category_object
    }
