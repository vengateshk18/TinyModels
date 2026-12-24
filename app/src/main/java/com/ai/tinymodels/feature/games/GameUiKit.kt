package com.ai.tinymodels.feature.games

import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.feature.tiny.tinyMood
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.Tiny
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SentimentDissatisfied
import androidx.compose.material.icons.filled.Handshake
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.core.ads.ExitBreak
import com.ai.tinymodels.core.ads.rememberExitAd
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.feature.chat.components.ModelFilePickerSheet
import com.ai.tinymodels.feature.chat.components.ModelLoadingDialog
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Top bar, insets, back handling and the model loading dialog shared by every game screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameScaffold(
    title: Int,
    state: GameUi<*>,
    onBack: () -> Unit,
    onCancelQueued: () -> Unit,
    trailing: String? = null,
    finished: Boolean = false,
    content: @Composable () -> Unit
) {
    val loading = state.work == GameWork.LOADING_MODEL || state.work == GameWork.SAVING
    val leaveResult = rememberExitAd(ExitBreak.GameResult, state.stored?.id.takeIf { finished })
    BackHandler(enabled = finished && !loading) { leaveResult(onBack) }
    BackHandler(enabled = loading) {}
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { GameScreenTitle(title) },
                expandedHeight = 52.dp,
                windowInsets = gameTopBarInsets(),
                navigationIcon = {
                    IconButton(onClick = { leaveResult(onBack) }, enabled = !loading) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    AnimatedContent(trailing, label = "Game counter", transitionSpec = {
                        (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                    }) { text ->
                        if (text != null) Text(text, Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (state.queued) GameQueueNotice(onCancelQueued)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) { content() }
        }
    }
    state.modelProgress?.let { ModelLoadingDialog(it) }
}

/** Setup step for model-backed games; see [GameSetupLayout]. */
@Composable
internal fun GameSetup(
    kind: GameTile,
    state: GameUi<*>,
    onBrowseModels: () -> Unit,
    onStart: (GameModelFile?) -> Unit,
    modelOptional: Boolean = false,
    startEnabled: Boolean = true,
    onRefreshFiles: () -> Unit = {},
    rules: Int? = null,
    busyLabel: Int = R.string.chat_loading_title,
    optionsTitle: Int = R.string.games_setup_options,
    special: SpecialOpponent? = null,
    options: (@Composable () -> Unit)? = null
) = GameSetupLayout(
    tile = kind,
    files = state.files,
    filesFailed = state.filesFailed,
    busy = state.busy,
    error = state.error?.label,
    onBrowseModels = onBrowseModels,
    onRefreshFiles = onRefreshFiles,
    onStart = onStart,
    rules = rules,
    modelOptional = modelOptional,
    startEnabled = startEnabled,
    busyLabel = busyLabel,
    optionsTitle = optionsTitle,
    special = special,
    options = options
)

/** Status headline that slides between messages, with a wave while the model is thinking. */
@Composable
internal fun GameStatus(text: String, thinking: Boolean, icon: ImageVector? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(thinking) { Tiny(TinyMood.THINKING, Modifier.size(44.dp), headOnly = true) }
        if (!thinking && icon != null) Icon(icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.tertiary)
        AnimatedContent(text, label = "Game status", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }
        ) { message ->
            Text(message, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, letterSpacing = (-.5).sp)
        }
    }
}

@Composable
internal fun ThinkingWave(modifier: Modifier = Modifier) {
    val wave = rememberInfiniteTransition(label = "Thinking")
    val phase by wave.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "Wave phase")
    val color = MaterialTheme.colorScheme.tertiary
    Canvas(modifier.size(30.dp)) {
        repeat(5) { index ->
            val x = (index + .5f) * size.width / 5
            val amplitude = (1 + sin(phase * 2 * PI - index * .95)).toFloat() / 2
            val radius = size.height * (.11f + .24f * amplitude)
            drawLine(color, Offset(x, center.y - radius), Offset(x, center.y + radius), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Errors with the recovery each one allows. */
@Composable
internal fun GameRecovery(
    state: GameUi<*>,
    onRetryModel: () -> Unit,
    onBrowseModels: () -> Unit,
    onBackup: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null
) {
    val error = state.error ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GamesNotice(error.label, error = true)
        when (error) {
            GameError.MISSING_MODEL -> OutlinedButton(onBrowseModels, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.games_browse_models))
            }
            GameError.MODEL_LOAD -> Button(onRetryModel, Modifier.fillMaxWidth()) { Text(stringResource(R.string.games_retry)) }
            else -> {
                if (onRetry != null) Button(onRetry, Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Text(stringResource(R.string.xo_ask_again))
                }
                if (onBackup != null && state.canUseBackup) OutlinedButton(onBackup, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.xo_backup_move))
                }
            }
        }
    }
}

/** The first moves are free choices; a best move is only worth offering once the game has a shape. */
internal const val MIN_MOVES_FOR_BEST_MOVE = 2

/** The earned best move in words, for players who cannot see the mark on the board. */
@Composable
internal fun BestMoveNote(text: String) {
    Surface(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(text, Modifier.padding(14.dp), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer)
    }
}

/** End-of-game banner that pops in, with confetti for a win. */
@Composable
internal fun GameResultBanner(
    outcome: GameOutcome,
    title: String,
    detail: String?,
    onPlayAgain: () -> Unit,
) {
    if (outcome == GameOutcome.IN_PROGRESS) return
    val colors = MaterialTheme.colorScheme
    val container = when (outcome) {
        GameOutcome.WIN -> colors.primaryContainer
        GameOutcome.LOSS -> colors.errorContainer
        else -> colors.secondaryContainer
    }
    val scale = remember { Animatable(.6f) }
    val haptics = rememberHaptics()
    LaunchedEffect(Unit) {
        if (outcome == GameOutcome.WIN) haptics.success()
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Box {
        Surface(
            color = container,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        ) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Tiny(outcome.tinyMood, Modifier.size(124.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Button(onPlayAgain, Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Replay, null)
                    Text(stringResource(R.string.xo_play_again), Modifier.padding(start = 8.dp))
                }
            }
        }
        if (outcome == GameOutcome.WIN) Confetti(Modifier.matchParentSize())
    }
}

/** A one-shot burst of colored pieces that fall and fade. */
@Composable
internal fun Confetti(modifier: Modifier = Modifier, pieces: Int = 42) {
    val colors = MaterialTheme.colorScheme
    val palette = listOf(colors.primary, colors.tertiary, colors.secondary, Color(0xFFFFC107), Color(0xFFEF5350))
    val seeds = remember { List(pieces) { Random.nextFloat() to Random.nextFloat() } }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(1_800, easing = LinearEasing)) }
    Canvas(modifier) {
        if (progress.value >= 1f) return@Canvas
        seeds.forEachIndexed { index, (angleSeed, speedSeed) ->
            val angle = -PI / 2 + (angleSeed - .5) * PI * 1.2
            val speed = size.minDimension * (.35f + speedSeed * .55f)
            val t = progress.value
            val x = center.x + (cos(angle) * speed * t).toFloat()
            val y = center.y + (sin(angle) * speed * t).toFloat() + size.height * .9f * t * t
            val alpha = (1f - t).coerceIn(0f, 1f)
            val w = 5.dp.toPx()
            rotate(t * 720f * (if (index % 2 == 0) 1 else -1), Offset(x, y)) {
                drawRect(palette[index % palette.size].copy(alpha = alpha), Offset(x - w / 2, y - w / 4),
                    androidx.compose.ui.geometry.Size(w, w / 2))
            }
        }
    }
}

/** Horizontal shake for a rejected answer; call [shake] and read [offset]. */
internal class Shake {
    val animatable = Animatable(0f)
    val offset: Float get() = animatable.value
    suspend fun shake() {
        animatable.snapTo(0f)
        animatable.animateTo(0f, keyframes {
            durationMillis = 420
            -18f at 50
            16f at 110
            -12f at 170
            9f at 230
            -5f at 290
            2f at 350
        })
    }
}

@Composable
internal fun rememberShake() = remember { Shake() }

/** Pop-in for a freshly added element, such as a placed disc or a new chat bubble. */
@Composable
internal fun PopIn(key: Any, content: @Composable () -> Unit) {
    val scale = remember(key) { Animatable(.4f) }
    LaunchedEffect(key) { scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) }
    Box(Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value; alpha = scale.value.coerceIn(0f, 1f) }) { content() }
}

internal val GameError.label: Int
    get() = when (this) {
        GameError.HISTORY -> R.string.games_history_error
        GameError.SAVE -> R.string.xo_save_failed
        GameError.SERVER_BUSY -> R.string.server_model_busy
        GameError.MISSING_MODEL -> R.string.xo_missing_model
        GameError.MODEL_LOAD -> R.string.xo_load_failed
        GameError.MODEL_REPLY -> R.string.games_model_reply_failed
        GameError.INVALID_MOVE -> R.string.games_invalid_move
        GameError.NO_PAPERS -> R.string.games_quiz_no_papers
    }

/** Loading spinner or history error for a game opened from history. */
@Composable
internal fun GameOpening(state: GameUi<*>, onRetry: () -> Unit): Boolean {
    when {
        state.work == GameWork.LOADING_GAME -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        state.error == GameError.HISTORY && state.game == null -> Box(Modifier.padding(20.dp)) {
            GamesNotice(R.string.games_history_error, R.string.games_retry, onRetry, error = true)
        }
        else -> return false
    }
    return true
}

@Composable
internal fun scaleInOnce(): androidx.compose.animation.EnterTransition = scaleIn(initialScale = .8f) + fadeIn()

@Composable
internal fun BoxedChip(text: String, color: Color, contentColor: Color) {
    Surface(color = color, contentColor = contentColor, shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.dp, Color.Transparent)) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge)
    }
}

/** Height of the two-pane board column, or null while stacked; lets a pane's controls fit short landscape windows. */
internal val LocalGamePaneHeight = compositionLocalOf<Dp?> { null }

/** Top bar insets that also keep the back button and counters clear of a side cutout in landscape. */
@Composable
internal fun gameTopBarInsets(): WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

/**
 * Uses measured space after insets (see [GameLayoutSpec.mode]); each landscape pane can scroll independently.
 * The mode is decided before the keyboard is subtracted, so opening the IME never flips the layout; the
 * scrolling panes pad for the IME instead, keeping a focused text field in view.
 * A non-null [primaryFollow] scrolls the primary content to its end whenever it changes, such as on a new turn.
 */
@Composable
internal fun AdaptiveGamePanes(
    modifier: Modifier = Modifier,
    stackedWidth: Dp = 520.dp,
    primaryWeight: Float = 1f,
    primaryFollow: Any? = null,
    primary: @Composable (boardHeight: Dp?) -> Unit,
    secondary: @Composable (wide: Boolean) -> Unit,
) {
    val currentPrimary = rememberUpdatedState(primary)
    val currentSecondary = rememberUpdatedState(secondary)
    val first = remember {
        movableContentOf<Dp?> { height -> currentPrimary.value(height) }
    }
    val second = remember {
        movableContentOf<Boolean> { wide -> currentSecondary.value(wide) }
    }
    val stackedScroll = rememberScrollState()
    val leftScroll = rememberScrollState()
    val rightScroll = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
        val wide = GameLayoutSpec.mode(maxWidth.value, maxHeight.value) == GamePaneMode.TWO_PANE
        if (primaryFollow != null) LaunchedEffect(primaryFollow, wide) {
            val scroll = if (wide) leftScroll else stackedScroll
            // Follow the content while it settles (bubbles and the thinking row animate in), then let go.
            withTimeoutOrNull(1_500) { snapshotFlow { scroll.maxValue }.collectLatest { scroll.animateScrollTo(it) } }
        }
        if (wide) {
            val boardHeight = GameLayoutSpec.boardViewport(maxHeight.value).dp
            CompositionLocalProvider(LocalGamePaneHeight provides maxHeight) {
                Row(
                    Modifier.widthIn(max = GameLayoutSpec.TWO_PANE_MAX_WIDTH.dp).fillMaxWidth().fillMaxHeight()
                        .padding(horizontal = GameLayoutSpec.TWO_PANE_PADDING_H.dp, vertical = GameLayoutSpec.TWO_PANE_PADDING_V.dp),
                    horizontalArrangement = Arrangement.spacedBy(GameLayoutSpec.PANE_GAP.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        Modifier.weight(primaryWeight).verticalScroll(leftScroll),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) { first(boardHeight) }
                    Column(
                        Modifier.weight(1f).imePadding().verticalScroll(rightScroll),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) { second(true) }
                }
            }
        } else {
            Column(
                Modifier.widthIn(max = stackedWidth).fillMaxWidth().imePadding().verticalScroll(stackedScroll)
                    .padding(horizontal = GameLayoutSpec.STACKED_PADDING_H.dp, vertical = GameLayoutSpec.STACKED_PADDING_V.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                first(null)
                second(false)
            }
        }
    }
}

/** Centres a board and caps its width; in two panes the cap follows the pane height through [shape]. */
@Composable
internal fun GameBoardFrame(
    viewportHeight: Dp?,
    shape: BoardShape = BoardShape.Square,
    maxWidth: Dp = 520.dp,
    content: @Composable () -> Unit,
) {
    val cap = GameLayoutSpec.boardWidth(viewportHeight?.value, shape, maxWidth.value).dp
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = cap).fillMaxWidth()) { content() }
    }
}
