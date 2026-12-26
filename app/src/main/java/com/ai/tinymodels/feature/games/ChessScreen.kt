package com.ai.tinymodels.feature.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ads.RewardAdButton
import com.ai.tinymodels.core.ads.RewardUnit
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameSide
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.ChessModel
import com.ai.tinymodels.domain.games.chess.ChessResult
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.domain.games.chess.outcome
import com.ai.tinymodels.domain.model.modelFileDisplayName
import com.ai.tinymodels.feature.documents.AddOnControls
import com.ai.tinymodels.feature.home.PeekOver
import com.ai.tinymodels.feature.imagegen.ImageConsentDocument
import com.ai.tinymodels.feature.imagegen.ImageDownloadConsentSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class SideChoice { WHITE, RANDOM, BLACK }

private val BOARD_MAX = 720.dp

@Composable
internal fun ChessScreen(onBack: () -> Unit, onBrowseModels: () -> Unit, onPlayAgain: () -> Unit, viewModel: ChessViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val board by viewModel.board.collectAsStateWithLifecycle()
    val game = state.game
    GameScaffold(
        R.string.chess_name, state, onBack, viewModel::stopThinking,
        finished = game != null && game.result != ChessResult.IN_PROGRESS,
        trailing = game?.let { stringResource(R.string.chess_move_number, it.position.moveNumber) }
    ) {
        if (GameOpening(state, viewModel::reopen)) return@GameScaffold
        if (game == null) ChessSetup(state, viewModel, onBrowseModels)
        else ChessTable(state, board, game, viewModel, onBrowseModels, onPlayAgain)
    }
}

@Composable
private fun ChessSetup(state: GameUi<ChessGame>, viewModel: ChessViewModel, onBrowseModels: () -> Unit) {
    val download by viewModel.download.collectAsStateWithLifecycle()
    var side by rememberSaveable { mutableStateOf(SideChoice.WHITE) }
    var level by rememberSaveable { mutableStateOf(GameLevel.MEDIUM) }
    GameSetup(
        GameTile.CHESS, state, onBrowseModels, onRefreshFiles = viewModel::refreshFiles,
        onStart = { model ->
            model?.let {
                viewModel.start(it, when (side) { SideChoice.WHITE -> true; SideChoice.BLACK -> false; SideChoice.RANDOM -> listOf(true, false).random() }, level)
            }
        },
        optionsTitle = R.string.chess_side,
        special = SpecialOpponent(ChessModel.FILE, ready = download == AddOnState.Ready, others = R.string.chess_model_own) { selected, select ->
            ChessModelCard(download, selected, !state.busy, select, viewModel::downloadModel, viewModel::cancelDownload, viewModel::discardDownload)
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ChoiceCards(
                listOf(
                    SetupChoice(SideChoice.WHITE, stringResource(R.string.chess_white)) { _ -> ChessPieceIcon(PieceKind.KING, true, Modifier.size(34.dp)) },
                    SetupChoice(SideChoice.RANDOM, stringResource(R.string.chess_random)) { ink -> Icon(Icons.Filled.Shuffle, null, Modifier.size(26.dp), tint = ink) },
                    SetupChoice(SideChoice.BLACK, stringResource(R.string.chess_black)) { _ -> ChessPieceIcon(PieceKind.KING, false, Modifier.size(34.dp)) }
                ),
                selected = side, enabled = !state.busy
            ) { side = it }
            GameLevelPicker(level, enabled = !state.busy, detail = { chessLevelDetail(it) }) { level = it }
        }
    }
}

private fun chessLevelDetail(level: GameLevel): Int = when (level) {
    GameLevel.EASY -> R.string.chess_level_easy
    GameLevel.MEDIUM -> R.string.chess_level_medium
    GameLevel.HARD -> R.string.chess_level_hard
    GameLevel.MASTER -> R.string.chess_level_master
}

/** The model made for this game: what it is, its licence, and its download. */
@Composable
private fun ChessModelCard(download: AddOnState?, selected: Boolean, enabled: Boolean, onSelect: () -> Unit, onDownload: () -> Unit, onCancel: () -> Unit, onDiscard: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val squares = remember(colors) { ChessColors.of(colors) }
    var terms by rememberSaveable { mutableStateOf(false) }
    val size = Formatters.formatBytes(ChessModel.SIZE_BYTES, context.resources)
    Surface(
        shape = RoundedCornerShape(22.dp), color = if (selected) colors.primaryContainer.copy(alpha = .45f) else colors.surfaceContainer,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant)
    ) {
        Column(
            Modifier.fillMaxWidth().selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect).padding(14.dp).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(62.dp).clip(RoundedCornerShape(16.dp)).background(squares.dark), contentAlignment = Alignment.Center) {
                    ChessPieceIcon(PieceKind.KNIGHT, true, Modifier.size(54.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        stringResource(R.string.chess_model_recommended), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.onSecondaryContainer,
                        modifier = Modifier.background(colors.secondaryContainer, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                    Text(ChessModel.NAME, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (download == AddOnState.Ready) stringResource(R.string.chess_model_ready) else stringResource(R.string.chess_model_body, size),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                    )
                }
                Icon(if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null, tint = if (selected) colors.primary else colors.onSurfaceVariant)
            }
            if (download != null && download != AddOnState.Ready) AddOnControls(download, onDownload = { onSelect(); terms = true }, onCancel = onCancel, onDiscard = onDiscard)
            Text(
                stringResource(R.string.chess_license, ChessModel.LICENSE_NAME), style = MaterialTheme.typography.labelMedium, color = colors.primary,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { terms = true }.padding(vertical = 4.dp)
            )
        }
    }
    if (terms) ImageDownloadConsentSheet(
        title = ChessModel.NAME, size = size,
        documents = listOf(ImageConsentDocument(ChessModel.LICENSE_NAME, ChessModel.LICENSE_ASSET) {
            withContext(Dispatchers.IO) { context.assets.open(ChessModel.LICENSE_ASSET).bufferedReader().use { it.readText() } }
        }),
        sourcePageUrl = ChessModel.PAGE_URL, onDismiss = { terms = false }
    ) {
        terms = false
        if (download != AddOnState.Ready && download !is AddOnState.Downloading) onDownload()
    }
}

@Composable
private fun ChessTable(
    state: GameUi<ChessGame>, board: ChessBoardUi, game: ChessGame, viewModel: ChessViewModel, onBrowseModels: () -> Unit, onPlayAgain: () -> Unit
) {
    var turned by rememberSaveable { mutableStateOf(false) }
    var askGiveUp by rememberSaveable { mutableStateOf(false) }
    val running = game.result == ChessResult.IN_PROGRESS
    val canMove = state.work == null && state.modelReady && game.humanTurn && running
    val status = when {
        game.humanWins -> stringResource(R.string.xo_you_win)
        game.result.isDraw -> stringResource(R.string.xo_draw)
        !running -> stringResource(R.string.xo_model_wins)
        state.work == GameWork.THINKING && !state.queued -> stringResource(R.string.xo_thinking)
        state.work == GameWork.LOADING_MODEL -> stringResource(R.string.chat_loading_title)
        !state.modelReady -> stringResource(R.string.xo_model_needed)
        game.humanTurn -> stringResource(if (game.position.inCheck) R.string.chess_check else R.string.xo_your_turn)
        else -> stringResource(R.string.xo_model_turn)
    }
    val stored = state.stored
    val name = if (stored?.model == ChessModel.FILE) ChessModel.NAME else stored?.model?.fileName?.modelFileDisplayName().orEmpty()
    val level = stored?.side?.let { GameSide.decode(it).second } ?: GameLevel.DEFAULT
    val mood = chessMood(game, state.work)
    val pieces: @Composable () -> Unit = {
        ChessBoard(game, board, canMove, whiteBelow = game.humanWhite != turned, onMove = viewModel::move)
    }

    AdaptiveGamePanes(
        stackedWidth = BOARD_MAX + 40.dp,
        primaryWeight = 1.15f,
        primary = { height ->
            if (height != null) GameBoardFrame(height, maxWidth = BOARD_MAX) { pieces() }
            // Upright, Tiny looks over the board it plays on.
            else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PeekOver("chess", mood, atStart = false, size = 92.dp, beside = { Opponent(name, level, status, game) }) { pieces() }
                Player(game)
            }
        },
        secondary = { wide ->
            // The antenna needs a little room below the edge of this pane.
            if (wide) Box(Modifier.padding(top = 14.dp)) { PeekOver("chess", mood, atStart = false, size = 84.dp, beside = {
                Text(status, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }) {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Opponent(name, level, null, game)
                        Player(game)
                    }
                }
            } }
            GameRecovery(state, viewModel::retryModel, onBrowseModels, onBackup = viewModel::useBackupMove, onRetry = viewModel::askAgain.takeIf { !game.humanTurn })
            GameResultBanner(game.outcome, status, resultDetail(game), onPlayAgain)
            if (running) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TableButton(Icons.AutoMirrored.Filled.Undo, R.string.chess_take_back, state.work == null && game.takeBack() != null, viewModel::takeBack)
                    TableButton(Icons.Filled.SwapVert, R.string.chess_turn_board, true) { turned = !turned }
                    TableButton(Icons.Filled.Flag, R.string.chess_give_up, state.work == null && game.moves.isNotEmpty()) { askGiveUp = true }
                }
                if (state.work == GameWork.THINKING && !state.queued && level == GameLevel.MASTER) OutlinedButton(viewModel::stopThinking, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.xo_stop))
                }
                val hint = board.hint
                if (hint != null) BestMoveNote(stringResource(R.string.chess_best_move, game.position.san(hint)))
                else if (canMove && game.moves.size >= MIN_MOVES_FOR_BEST_MOVE) RewardAdButton(
                    RewardUnit.BestMove, stringResource(R.string.games_best_move), stringResource(R.string.games_best_move_body), viewModel::showBestMove
                )
                if (!game.humanTurn && state.work == null && state.modelReady && state.error == null) OutlinedButton(viewModel::askAgain, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.xo_ask_again))
                }
                board.winChance?.let { WinChance(it, game.humanWhite) }
                ModelSaysCard(state.modelSays)
            }
            if (game.moves.isNotEmpty()) MoveList(game.sans)
        }
    )

    if (board.promoting != null) PromotionDialog(game.humanWhite, viewModel::promote)
    if (askGiveUp) AlertDialog(
        onDismissRequest = { askGiveUp = false },
        title = { Text(stringResource(R.string.chess_give_up_question)) },
        text = { Text(stringResource(R.string.chess_give_up_body)) },
        confirmButton = { TextButton({ askGiveUp = false; viewModel.resign() }) { Text(stringResource(R.string.chess_give_up), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ askGiveUp = false }) { Text(stringResource(R.string.common_cancel)) } }
    )
}

@Composable
private fun resultDetail(game: ChessGame): String? = when (game.result) {
    ChessResult.IN_PROGRESS -> null
    ChessResult.WHITE_WINS, ChessResult.BLACK_WINS -> stringResource(if (game.resigned) R.string.chess_gave_up else R.string.chess_checkmate)
    ChessResult.STALEMATE -> stringResource(R.string.chess_stalemate)
    ChessResult.REPETITION -> stringResource(R.string.chess_repetition)
    ChessResult.FIFTY_MOVES -> stringResource(R.string.chess_fifty_moves)
    ChessResult.NOT_ENOUGH_PIECES -> stringResource(R.string.chess_not_enough)
}

/** The model's name and what it has taken. [status] stands here when Tiny looks over the board. */
@Composable
private fun Opponent(name: String, level: GameLevel, status: String?, game: ChessGame) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (status != null) GameStatusLine(status)
        Text(
            "$name · ${stringResource(GameLevelCopy.name(level))}", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Captured(game, byWhite = !game.humanWhite)
    }
}

@Composable
private fun GameStatusLine(text: String) = GameStatus(text, thinking = false)

@Composable
private fun Player(game: ChessGame) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.xo_you), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Captured(game, byWhite = game.humanWhite)
    }
}

/** Taken pieces side by side, the lead in points after them. */
@Composable
private fun Captured(game: ChessGame, byWhite: Boolean) {
    val taken = remember(game, byWhite) { game.capturedBy(byWhite) }
    val lead = remember(game, byWhite) { game.lead(byWhite) }
    Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        taken.forEachIndexed { index, kind ->
            // Equal pieces overlap, so even many of them fit in one line.
            ChessPieceIcon(kind, !byWhite, Modifier.offset(x = (-11).dp * index).size(23.dp))
        }
        if (lead > 0) Text("+$lead", Modifier.offset(x = (-11).dp * taken.size).padding(start = if (taken.isEmpty()) 0.dp else 14.dp),
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

/** How the model judges the position, from the player's side. */
@Composable
private fun WinChance(chance: Float, white: Boolean) {
    val shown by animateFloatAsState(chance.coerceIn(.02f, .98f), tween(700, easing = FastOutSlowInEasing), label = "Chance to win")
    val mine = if (white) Color(0xFFF7F0E0) else Color(0xFF2B2E42)
    val other = if (white) Color(0xFF2B2E42) else Color(0xFFF7F0E0)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.chess_win_chance, (chance * 100).toInt()), style = MaterialTheme.typography.labelLarge)
        Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(other).padding(0.dp)) {
            Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(mine))
        }
    }
}

@Composable
private fun MoveList(sans: List<String>) {
    val scroll = rememberScrollState()
    LaunchedEffect(sans.size, scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = colors.surfaceContainer) {
        Row(Modifier.horizontalScroll(scroll).padding(horizontal = 12.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            sans.forEachIndexed { index, san ->
                if (index % 2 == 0) Text("${index / 2 + 1}.", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                val last = index == sans.lastIndex
                Text(
                    san, style = MaterialTheme.typography.labelLarge, fontWeight = if (last) FontWeight.Black else FontWeight.Medium,
                    color = if (last) colors.onPrimaryContainer else colors.onSurface,
                    modifier = if (last) Modifier.background(colors.primaryContainer, RoundedCornerShape(7.dp)).padding(horizontal = 7.dp, vertical = 2.dp) else Modifier
                )
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TableButton(icon: ImageVector, label: Int, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick, Modifier.weight(1f).heightIn(min = 56.dp), enabled = enabled, shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh,
        contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = .4f)
    ) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
            Icon(icon, null, Modifier.size(20.dp))
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

@Composable
private fun PromotionDialog(white: Boolean, onPick: (PieceKind?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val squares = remember(colors) { ChessColors.of(colors) }
    Dialog(onDismissRequest = { onPick(null) }) {
        Surface(shape = RoundedCornerShape(26.dp), color = colors.surfaceContainerHigh) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.chess_promote), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    PieceKind.PROMOTIONS.forEachIndexed { index, kind ->
                        val label = stringResource(kind.label)
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(if (index % 2 == 0) squares.dark else squares.light)
                                .clickable(role = Role.Button) { onPick(kind) }.semantics { contentDescription = label },
                            contentAlignment = Alignment.Center
                        ) { ChessPieceIcon(kind, white, Modifier.fillMaxWidth(.9f).aspectRatio(1f)) }
                    }
                }
            }
        }
    }
}

/** A knight on a small board, for the list of games and the setup page. */
@Composable
internal fun ChessPoster(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val squares = remember(colors) { ChessColors.of(colors) }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth(.92f).aspectRatio(1f).clip(RoundedCornerShape(18.dp))) {
            val cell = size.width / 3
            for (row in 0..2) for (column in 0..2) drawRect(
                if ((row + column) % 2 == 0) squares.light else squares.dark,
                androidx.compose.ui.geometry.Offset(column * cell, row * cell), androidx.compose.ui.geometry.Size(cell, cell)
            )
        }
        ChessPieceIcon(PieceKind.KNIGHT, true, Modifier.fillMaxWidth(.86f).aspectRatio(1f))
    }
}
