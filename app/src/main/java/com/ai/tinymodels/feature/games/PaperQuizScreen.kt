package com.ai.tinymodels.feature.games

import androidx.compose.ui.text.style.TextDecoration
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.ads.RewardButton
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.PaperQuizGame
import com.ai.tinymodels.domain.games.QuizKind
import com.ai.tinymodels.domain.games.QuizQuestion
import com.ai.tinymodels.feature.home.StreakFlame

@Composable
internal fun PaperQuizScreen(
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    onPlayAgain: () -> Unit,
    onOpenPaper: (String) -> Unit,
    viewModel: PaperQuizViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val game = state.game
    GameScaffold(R.string.quiz_name, state, onBack, viewModel::stopThinking,
        finished = game != null && game.outcome != GameOutcome.IN_PROGRESS,
        trailing = game?.let { stringResource(R.string.quiz_progress, it.index + 1, it.questions.size) }) {
        if (GameOpening(state, viewModel::reopen)) return@GameScaffold
        if (game == null) {
            GameSetup(GameTile.PAPER_QUIZ, state, onBrowseModels, onRefreshFiles = viewModel::refreshFiles,
                onStart = viewModel::start, modelOptional = true, rules = R.string.quiz_rules,
                busyLabel = when {
                    state.work == GameWork.THINKING && !state.queued -> R.string.quiz_writing
                    state.work == GameWork.LOADING_MODEL -> R.string.chat_loading_title
                    else -> R.string.chat_activity_preparing
                })
            return@GameScaffold
        }
        AdaptiveGamePanes(
            primary = { _ ->
                GameStage(quizScene(game), beside = { ScoreHeader(game) }) { AnimatedContent(game.index, label = "Quiz question", transitionSpec = {
                    (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it } + fadeOut())
                }) { index ->
                    QuestionPrompt(game.questions[index])
                } }
            },
            secondary = { _ ->
                AnimatedContent(game.index, label = "Quiz options", transitionSpec = {
                    fadeIn() togetherWith fadeOut()
                }) { index ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val question = game.questions[index]
                        val chosen = game.answers[index]
                        question.options.forEachIndexed { optionIndex, option ->
                            QuizOption(option, optionIndex, question.answer, chosen,
                                enabled = index == game.index && chosen == null && !state.busy && optionIndex !in game.removed[index],
                                removed = optionIndex in game.removed[index]) {
                                viewModel.answer(optionIndex)
                            }
                        }
                    }
                }
                GameRecovery(state, viewModel::retryModel, onBrowseModels)
                if (game.canHint) RewardButton(RewardUnit.BestMove, stringResource(R.string.riddles_hint), viewModel::hint, enabled = !state.busy)
                val answered = game.answered
                if (answered != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.OutlinedButton({ onOpenPaper(game.question.paperId) }, Modifier.weight(1f)) {
                            Text(stringResource(R.string.quiz_open_paper))
                        }
                        if (!game.finished) Button(viewModel::next, Modifier.weight(1f), enabled = !state.busy) {
                            Text(stringResource(R.string.riddles_next))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp).size(18.dp))
                        }
                    }
                }
                if (game.finished) {
                    GameResult(state.stored?.id, game.outcome, stringResource(R.string.quiz_score, game.score, game.questions.size),
                        stringResource(R.string.quiz_need, (game.questions.size * 3 + 4) / 5), onPlayAgain)
                }
            }
        )
    }
}

@Composable
private fun ScoreHeader(game: PaperQuizGame) {
    val colors = MaterialTheme.colorScheme
    val score by animateIntAsState(game.score, tween(600), label = "Quiz score")
    val progress by animateFloatAsState(game.answers.count { it != null } / game.questions.size.toFloat(), label = "Quiz progress")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.quiz_score_label, score), Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            AnimatedVisibility(game.combo >= 2, enter = scaleIn() + fadeIn(), exit = fadeOut()) {
                Surface(color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer, shape = CircleShape) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        StreakFlame(Modifier.size(16.dp))
                        Text(stringResource(R.string.quiz_combo, game.combo), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun QuestionPrompt(question: QuizQuestion) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.inverseSurface, contentColor = colors.inverseOnSurface, shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (question.kind == QuizKind.MODEL) Icon(Icons.Filled.AutoAwesome, null, Modifier.size(16.dp),
                        tint = colors.inversePrimary)
                    Text(stringResource(question.kind.label), style = MaterialTheme.typography.labelLarge, color = colors.inversePrimary)
                }
                Text(
                    if (question.kind == QuizKind.UPVOTES) stringResource(R.string.quiz_upvotes_question) else question.prompt,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

}

@Composable
private fun QuizOption(text: String, index: Int, answer: Int, chosen: Int?, enabled: Boolean, removed: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val revealed = chosen != null
    val correct = index == answer
    val picked = index == chosen
    val fill by animateColorAsState(when {
        revealed && correct -> colors.primaryContainer
        revealed && picked -> colors.errorContainer
        else -> colors.surfaceContainer
    }, tween(400), label = "Option fill")
    val border by animateColorAsState(when {
        revealed && correct -> colors.primary
        revealed && picked -> colors.error
        else -> colors.outlineVariant
    }, label = "Option border")
    val shake = rememberShake()
    LaunchedEffect(picked && !correct) { if (picked && !correct) shake.shake() }
    val dim by animateFloatAsState(if (removed) .3f else if (revealed && !correct && !picked) .55f else 1f, label = "Option dim")
    Surface(
        onClick = onClick, enabled = enabled, color = fill, shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (revealed && (correct || picked)) 2.dp else 1.dp, border),
        modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = shake.offset * density; alpha = dim }
            .semantics { role = Role.RadioButton }
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${'A' + index}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = colors.primary)
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, textDecoration = if (removed) TextDecoration.LineThrough else null)
            AnimatedVisibility(revealed && (correct || picked), enter = scaleIn() + fadeIn()) {
                Icon(if (correct) Icons.Filled.CheckCircle else Icons.Filled.Cancel, null,
                    tint = if (correct) colors.primary else colors.error)
            }
        }
    }
}

private val QuizKind.label: Int
    get() = when (this) {
        QuizKind.SUMMARY -> R.string.quiz_kind_summary
        QuizKind.UPVOTES -> R.string.quiz_kind_upvotes
        QuizKind.MODEL -> R.string.quiz_kind_model
    }
