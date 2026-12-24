package com.ai.tinymodels.feature.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.RewardAdButton
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.domain.games.DailyWord
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.LetterMark
import com.ai.tinymodels.domain.games.WordGame
import com.ai.tinymodels.domain.games.WordHint
import com.ai.tinymodels.domain.games.WordStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun WordsScreen(
    onBack: () -> Unit,
    onBrowseModels: () -> Unit,
    onPlayAgain: () -> Unit,
    viewModel: WordsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val game = state.game
    GameScaffold(if (state.stored?.id?.let(DailyWord::date) != null) R.string.daily_word_title else R.string.words_name, state, onBack, viewModel::stopThinking,
        finished = game != null && game.outcome != GameOutcome.IN_PROGRESS,
        trailing = game?.let { stringResource(R.string.words_tries, it.guesses.size, WordGame.MAX_GUESSES) }) {
        if (GameOpening(state, viewModel::reopen)) return@GameScaffold
        if (game == null) {
            GameSetup(GameTile.WORDS, state, onBrowseModels, onRefreshFiles = viewModel::refreshFiles, onStart = { model -> model?.let(viewModel::start) }, rules = R.string.words_rules)
            return@GameScaffold
        }
        var typed by rememberSaveable(game.guesses.size) { mutableStateOf("") }
        val shake = rememberShake()
        val scope = rememberCoroutineScope()
        val submit = {
            if (!viewModel.guess(typed)) scope.launch { shake.shake() } else typed = ""
        }
        val status = when (game.status) {
            WordStatus.WON -> stringResource(R.string.words_won)
            WordStatus.LOST -> stringResource(R.string.words_lost, game.secret.uppercase())
            WordStatus.PLAYING -> stringResource(when {
                state.work == GameWork.THINKING && !state.queued -> R.string.words_thinking
                else -> R.string.words_guess_prompt
            })
        }
        val thinking = state.work == GameWork.THINKING && !state.queued
        AdaptiveGamePanes(
            stackedWidth = 460.dp,
            primary = { viewport ->
                // In two panes the status moves beside the board, so the board can use the full pane height.
                if (viewport == null) GameStatus(status, thinking)
                GameBoardFrame(viewport, WordBoardShape, maxWidth = 420.dp) {
                    WordBoard(game, typed, shake.offset, won = game.status == WordStatus.WON)
                }
            },
            secondary = { wide ->
                if (wide) GameStatus(status, thinking)
                Hints(game)
                GameRecovery(state, viewModel::retryModel, onBrowseModels)
                if (game.status == WordStatus.PLAYING) {
                    Keyboard(game.keyboard, enabled = !state.busy,
                        onLetter = { if (typed.length < WordGame.LENGTH) typed += it },
                        onDelete = { typed = typed.dropLast(1) },
                        onEnter = { submit() })
                    if (game.canEarnHint && !state.busy) RewardAdButton(
                        RewardUnit.WordHint, stringResource(R.string.words_bonus_hint),
                        stringResource(R.string.words_bonus_hint_body), viewModel::rewardHint
                    ) else FilledTonalButton(viewModel::hint, Modifier.fillMaxWidth(), enabled = !state.busy && game.hintsLeft > 0) {
                        Icon(Icons.Filled.Lightbulb, null, Modifier.size(18.dp))
                        Text(pluralStringResource(R.plurals.words_hints_left, game.hintsLeft, game.hintsLeft), Modifier.padding(start = 8.dp))
                    }
                } else {
                    GameResultBanner(game.outcome,
                        stringResource(if (game.status == WordStatus.WON) R.string.words_won else R.string.words_lost_title),
                        stringResource(R.string.words_answer, game.secret.uppercase()), onPlayAgain)
                }
            }
        )
    }
}

/** Five letters across, six guesses down, 6dp apart; sizes the board from the pane height in landscape. */
private val WordBoardShape = BoardShape.TileGrid(columns = WordGame.LENGTH, rows = WordGame.MAX_GUESSES, gap = 6f)

@Composable
private fun WordBoard(game: WordGame, typed: String, shake: Float, won: Boolean) = BoxWithConstraints {
    val screen = LocalDensity.current
    val tile = WordBoardShape.tileForWidth(maxWidth.value)
    val letterSize = with(screen) { GameLayoutSpec.letterSize(tile, fontScale).dp.toSp() }
    Column(verticalArrangement = Arrangement.spacedBy(WordBoardShape.gap.dp)) {
        repeat(WordGame.MAX_GUESSES) { row ->
            val guess = game.guesses.getOrNull(row)
            val active = row == game.guesses.size && game.status == WordStatus.PLAYING
            val letters = guess ?: if (active) typed else ""
            val marks = guess?.let { WordGame.score(game.secret, it) }
            val winningRow = won && guess == game.secret
            Row(
                Modifier.fillMaxWidth().graphicsLayer { if (active) translationX = shake * density },
                horizontalArrangement = Arrangement.spacedBy(WordBoardShape.gap.dp)
            ) {
                repeat(WordGame.LENGTH) { column ->
                    LetterTile(
                        letter = letters.getOrNull(column),
                        mark = marks?.get(column),
                        revealDelay = column * 140,
                        bounceDelay = if (winningRow) 700 + column * 90 else null,
                        letterSize = letterSize,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Flips to reveal its colour once scored, pops when typed, and hops in a wave on a win. */
@Composable
private fun LetterTile(letter: Char?, mark: LetterMark?, revealDelay: Int, bounceDelay: Int?, letterSize: TextUnit,
    modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val flip = remember(mark != null) { Animatable(if (mark != null) 0f else 180f) }
    LaunchedEffect(mark) {
        if (mark != null && flip.value < 180f) {
            delay(revealDelay.toLong())
            flip.animateTo(180f, tween(420))
        }
    }
    val pop = remember { Animatable(1f) }
    LaunchedEffect(letter) {
        if (letter != null && mark == null) {
            pop.snapTo(1.12f)
            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }
    val hop = remember { Animatable(0f) }
    LaunchedEffect(bounceDelay) {
        if (bounceDelay != null) {
            delay(bounceDelay.toLong())
            hop.animateTo(-14f, tween(140))
            hop.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }
    val revealed = flip.value >= 90f && mark != null
    val fill = if (revealed) mark!!.color() else Color.Transparent
    val ink = if (revealed) Color.White else colors.onSurface
    val description = letter?.let { "${it.uppercaseChar()} ${mark?.let { m -> stringResource(m.label) }.orEmpty()}" }.orEmpty()
    Box(
        modifier.aspectRatio(1f)
            .graphicsLayer {
                rotationX = if (flip.value > 90f) flip.value - 180f else flip.value
                cameraDistance = 12 * density
                scaleX = pop.value
                scaleY = pop.value
                translationY = hop.value * density
            }
            .clip(RoundedCornerShape(8.dp))
            .background(fill)
            .border(2.dp, if (revealed) fill else if (letter != null) colors.outline else colors.outlineVariant,
                RoundedCornerShape(8.dp))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (letter != null) Text(letter.uppercase(), color = ink, fontWeight = FontWeight.Black, fontSize = letterSize)
    }
}

@Composable
private fun LetterMark.color(): Color = when (this) {
    LetterMark.CORRECT -> Color(0xFF43A047)
    LetterMark.PRESENT -> Color(0xFFF9A825)
    // A dim neutral, so ruled-out letters recede instead of looking highlighted.
    LetterMark.ABSENT -> if (MaterialTheme.colorScheme.surface.luminance() < .5f) Color(0xFF3A3A3C) else Color(0xFF787C7E)
}

private val LetterMark.label: Int
    get() = when (this) {
        LetterMark.CORRECT -> R.string.words_mark_correct
        LetterMark.PRESENT -> R.string.words_mark_present
        LetterMark.ABSENT -> R.string.words_mark_absent
    }

@Composable
private fun Hints(game: WordGame) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Hints restored with the game are shown at once; hints added while playing slide in.
        val restored = remember { game.hints.size }
        game.hints.forEachIndexed { index, hint ->
            val shown = remember(hint) { MutableTransitionState(index < restored).apply { targetState = true } }
            AnimatedVisibility(shown, enter = expandVertically() + fadeIn()) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lightbulb, null, Modifier.size(18.dp))
                        Text(
                            when (hint) {
                                is WordHint.Clue -> hint.text
                                is WordHint.Letter -> stringResource(R.string.words_letter_hint, hint.position + 1,
                                    hint.letter.uppercaseChar().toString())
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Keyboard(
    marks: Map<Char, LetterMark>,
    enabled: Boolean,
    onLetter: (Char) -> Unit,
    onDelete: () -> Unit,
    onEnter: () -> Unit
) {
    val keyHeight = GameLayoutSpec.keyHeight(LocalGamePaneHeight.current?.value).dp
    val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (index == 2) Key(keyHeight, stringResource(R.string.words_enter), 1.5f, null, enabled, onEnter)
                row.forEach { letter -> Key(keyHeight, letter.uppercase(), 1f, marks[letter], enabled) { onLetter(letter) } }
                if (index == 2) Key(keyHeight, null, 1.5f, null, enabled, onDelete)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Key(
    keyHeight: Dp,
    label: String?,
    weight: Float,
    mark: LetterMark?,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(mark?.color() ?: colors.surfaceContainerHighest, tween(500), label = "Key color")
    val deleteLabel = stringResource(R.string.words_delete)
    Box(
        Modifier.weight(weight).height(keyHeight).clip(RoundedCornerShape(8.dp)).background(fill)
            .clickable(enabled = enabled, onClick = onClick)
            .then(if (label == null) Modifier.semantics { contentDescription = deleteLabel } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (label == null) Icon(Icons.AutoMirrored.Filled.Backspace, null, Modifier.size(20.dp))
        else Text(label, fontWeight = FontWeight.Bold, color = if (mark != null) Color.White else colors.onSurface,
            style = if (label.length > 1) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall,
            maxLines = 1)
    }
}
