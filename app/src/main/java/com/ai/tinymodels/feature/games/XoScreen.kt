package com.ai.tinymodels.feature.games

import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoGame
import com.ai.tinymodels.domain.games.XoMark
import com.ai.tinymodels.domain.games.XoResult
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.feature.chat.components.ModelFilePickerSheet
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
    BackHandler(enabled = loading) {}
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.xo_game_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                expandedHeight = 52.dp,
                actions = {
                    if (game != null) Text(stringResource(R.string.xo_moves_played, game.board.moves.length),
                        Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !loading) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                }
            )
        }
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            when {
                game != null -> MatchContent(
                    game, state, onPlayAgain, onBrowseModels,
                    onCell = viewModel::humanMove,
                    onRetry = viewModel::askAgain,
                    onBackup = viewModel::useBackupMove,
                    onAnalyze = viewModel::analyze,
                    onStop = viewModel::stopThinking
                )
                state.work == XoWork.LOADING_GAME -> CircularProgressIndicator(Modifier.padding(20.dp))
                state.error == XoError.HISTORY -> Box(Modifier.padding(20.dp)) {
                    GamesNotice(R.string.games_history_error, R.string.games_retry, viewModel::reopen, error = true)
                }
                else -> SetupContent(state, onBrowseModels, viewModel::refreshFiles, viewModel::start)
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
    onStart: (XoSide, GameModelFile) -> Unit
) {
    var side by rememberSaveable { mutableStateOf<XoSide?>(null) }
    var modelId by rememberSaveable { mutableStateOf<String?>(null) }
    var fileName by rememberSaveable { mutableStateOf<String?>(null) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val files = state.files.orEmpty()
    val selected = files.firstOrNull { it.modelId == modelId && it.fileName == fileName } ?: files.firstOrNull()
    val selection = selected?.let { GameModelFile(it.modelId, it.fileName) }
    val colors = MaterialTheme.colorScheme
    val chooseSide: @Composable () -> Unit = {
        PosterPanel(R.string.xo_choose_side, R.string.xo_you_open)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            XoSide.entries.forEach { option ->
                val picked = side == option
                val mark = when (option) { XoSide.X -> XoMark.X; XoSide.O -> XoMark.O; else -> null }
                val ink = if (mark == XoMark.O) colors.tertiary else colors.primary
                val fill by animateColorAsState(if (picked) ink.copy(alpha = .16f) else colors.surfaceContainer,
                    label = "Selected mark")
                Surface(modifier = Modifier.weight(1f).selectable(selected = picked, enabled = state.work == null,
                    role = Role.RadioButton, onClick = { side = option }),
                    color = fill, shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(if (picked) 2.dp else 1.dp, if (picked) ink else colors.outlineVariant)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (mark == null) Icon(Icons.Filled.Shuffle, null, Modifier.size(30.dp), tint = ink)
                        else MarkIcon(mark, Modifier.size(30.dp), ink)
                        Text(if (mark == null) stringResource(R.string.xo_random) else mark.name,
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
    val chooseFile: @Composable () -> Unit = {
        when {
            state.filesFailed -> GamesNotice(R.string.games_models_error, R.string.games_retry, onRefreshFiles, error = true)
            state.files == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            selection == null -> GamesNotice(R.string.xo_no_model, R.string.games_browse_models, onBrowseModels)
            else -> {
                Surface(
                    onClick = { showPicker = true },
                    enabled = state.work == null,
                    color = colors.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Memory, contentDescription = null)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.xo_choose_model), style = MaterialTheme.typography.labelMedium)
                            Text(selection.fileName.modelFileDisplayName(), style = MaterialTheme.typography.titleMedium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                }
                Button(
                    onClick = { side?.let { onStart(it, selection) } },
                    enabled = side != null && state.work == null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.xo_start)) }
            }
        }
        state.error?.let { GamesNotice(it.label, error = true) }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        if (maxWidth >= 520.dp && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { chooseSide() }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) { chooseFile() }
            }
        } else Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            chooseSide()
            chooseFile()
        }
    }
    if (showPicker) {
        ModelFilePickerSheet(
            files,
            activeModelId = selection?.modelId,
            activeFileName = selection?.fileName,
            onSelect = { id, file -> modelId = id; fileName = file; showPicker = false },
            onDismiss = { showPicker = false }
        )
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
    onStop: () -> Unit
) {
    val board = game.board
    val canPlay = state.work == null && state.modelReady && board.humanTurn
    val actions: @Composable () -> Unit = {
        MatchActions(game, state, onPlayAgain, onBrowseModels, onRetry, onBackup, onAnalyze, onStop)
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        if (maxWidth >= 460.dp && maxWidth > maxHeight) {
            val side = minOf(maxHeight, maxWidth * .52f, 480.dp)
            Row(Modifier.widthIn(max = 980.dp).fillMaxWidth().fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1.1f), contentAlignment = Alignment.Center) {
                    XoCourt(board, canPlay, onCell, Modifier.width(side))
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TurnHeader(game, state)
                    actions()
                }
            }
        } else {
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                TurnHeader(game, state)
                XoCourt(board, canPlay, onCell, Modifier.fillMaxWidth())
                actions()
            }
        }
    }
}

@Composable
private fun TurnHeader(game: XoGame, state: XoState) {
    val colors = MaterialTheme.colorScheme
    val board = game.board
    val finished = board.result != XoResult.IN_PROGRESS
    val thinking = state.work == XoWork.MODEL_TURN || state.work == XoWork.ANALYZING
    val status = when {
        finished -> board.result.label
        thinking -> R.string.xo_thinking
        state.work == XoWork.SAVING -> R.string.xo_saving
        state.work == XoWork.LOADING_MODEL -> R.string.chat_loading_title
        !state.modelReady -> R.string.xo_model_needed
        board.humanTurn -> R.string.xo_your_turn
        else -> R.string.xo_model_turn
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (thinking) ThinkingWave()
            else if (finished) Icon(
                if (board.result == XoResult.DRAW) Icons.Filled.DragHandle else Icons.Filled.EmojiEvents,
                null, Modifier.size(32.dp), tint = colors.tertiary)
            AnimatedContent(status, label = "Turn announcement",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(stringResource(it), style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerTab(board.humanMark, stringResource(R.string.xo_you), !finished && board.humanTurn, Modifier.weight(.75f))
            PlayerTab(board.humanMark.other, game.model.fileName.modelFileDisplayName(),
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
private fun ThinkingWave() {
    val wave = rememberInfiniteTransition(label = "Thinking")
    val phase by wave.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "Wave phase")
    val color = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.size(32.dp)) {
        repeat(5) { index ->
            val x = (index + .5f) * size.width / 5
            val amplitude = (1 + kotlin.math.sin(phase * 2 * Math.PI - index * .95)).toFloat() / 2
            val radius = size.height * (.11f + .24f * amplitude)
            drawLine(color, Offset(x, center.y - radius), Offset(x, center.y + radius), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun MatchActions(
    game: XoGame, state: XoState, onPlayAgain: () -> Unit, onBrowseModels: () -> Unit,
    onRetry: () -> Unit, onBackup: () -> Unit, onAnalyze: () -> Unit, onStop: () -> Unit
) {
    val board = game.board
    state.error?.let { GamesNotice(it.label, error = true) }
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
        board.result != XoResult.IN_PROGRESS -> Button(onPlayAgain, Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Replay, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.xo_play_again))
        }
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
        else -> FilledTonalButton(onAnalyze, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(20.dp))
            Spacer(Modifier.width(9.dp))
            Text(stringResource(if (state.analysis == null) R.string.xo_ask_model else R.string.xo_ask_again))
        }
    }
}

private val XoError.label: Int get() = when (this) {
    XoError.HISTORY -> R.string.games_history_error
    XoError.SAVE -> R.string.xo_save_failed
    XoError.MISSING_MODEL -> R.string.xo_missing_model
    XoError.MODEL_LOAD -> R.string.xo_load_failed
    XoError.MODEL_MOVE -> R.string.xo_move_failed
    XoError.INVALID_MOVE -> R.string.xo_invalid_move
    XoError.ANALYSIS -> R.string.xo_analysis_failed
}
