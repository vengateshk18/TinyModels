package com.ai.tinymodels.feature.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.rememberDecorLoop
import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.ChessMove
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.domain.games.chess.Squares
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The board. Tap a piece and then a square, or drag it. Pieces glide, a capture bursts into sparks, and a
 * king in check glows. Every square can also be reached with a screen reader.
 */
@Composable
internal fun ChessBoard(game: ChessGame, ui: ChessBoardUi, canMove: Boolean, whiteBelow: Boolean, onMove: (Int, Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val squares = remember(colors) { ChessColors.of(colors) }
    val haptics = rememberHaptics()
    var selected by remember { mutableStateOf<Int?>(null) }
    var held by remember { mutableStateOf<Offset?>(null) }
    /** A dropped piece waits on its new square until the move is saved. */
    var pending by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val position = game.position
    LaunchedEffect(game) { pending = null; selected = null; held = null }
    LaunchedEffect(canMove, ui.promoting) { if (canMove && ui.promoting == null) pending = null }
    val targets = remember(game, selected, canMove) {
        if (canMove && selected != null) position.legalMoves().filter { it.from == selected }.map { it.to }.toSet() else emptySet()
    }
    fun mine(square: Int) = position[square]?.white == game.humanWhite

    fun play(from: Int, to: Int) {
        pending = from to to
        selected = null
        haptics.tick()
        onMove(from, to)
    }

    fun tap(square: Int) {
        val from = selected
        when {
            from != null && square in targets -> play(from, square)
            mine(square) && square != from -> { selected = square; haptics.tick() }
            else -> selected = null
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(1f)) {
        val cell = with(LocalDensity.current) { maxWidth.toPx() } / 8
        val cellDp = maxWidth / 8
        // Lambdas, not ::tap: references to a local function count as equal, so an old one would stay.
        val currentTap by rememberUpdatedState<(Int) -> Unit> { tap(it) }
        val currentPlay by rememberUpdatedState<(Int, Int) -> Unit> { from, to -> play(from, to) }
        val currentTargets by rememberUpdatedState(targets)
        fun square(at: Offset) = squareAt((at.x / cell).toInt().coerceIn(0, 7), (at.y / cell).toInt().coerceIn(0, 7), whiteBelow)

        val touch = if (!canMove) Modifier else Modifier.pointerInput(game, whiteBelow, cell) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val from = square(down.position)
                if (!mine(from)) {
                    // Taps and scrolling of the page both start here; only a tap is ours.
                    val slop = awaitTouchSlopOrCancellation(down.id) { _, _ -> }
                    if (slop == null && currentEvent.changes.all { !it.pressed && !it.isConsumed }) currentTap(from)
                    return@awaitEachGesture
                }
                val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                if (start == null) {
                    if (currentEvent.changes.all { !it.pressed }) currentTap(from)
                    return@awaitEachGesture
                }
                selected = from
                haptics.tick()
                var last = start.position
                held = last
                val finished = drag(start.id) { change -> last = change.position; held = last; change.consume() }
                val to = square(last)
                val inside = last.x in 0f..cell * 8 && last.y in 0f..cell * 8
                if (finished && inside && to in currentTargets) currentPlay(from, to)
                held = null
            }
        }

        val pulse by rememberDecorLoop(1_400, reverse = true, easing = FastOutSlowInEasing)
        val measurer = rememberTextMeasurer(16)
        val label = TextStyle(fontSize = with(LocalDensity.current) { (cell * .18f).toSp() }, fontWeight = FontWeight.Bold)
        val king = if (position.inCheck) position.kingSquare(position.whiteToMove) else null
        val hover = held?.let(::square)?.takeIf { it in targets }
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).then(touch)) {
            fun corner(square: Int) = boardCell(square, whiteBelow).let { (column, row) -> Offset(column * cell, row * cell) }
            fun fill(square: Int, color: Color, alpha: Float) = drawRect(color, corner(square), Size(cell, cell), alpha)
            for (square in 0..63) {
                val dark = (Squares.file(square) + Squares.rank(square)) % 2 == 0
                fill(square, if (dark) squares.dark else squares.light, 1f)
            }
            game.lastMove?.let { fill(it.from, colors.tertiary, .32f); fill(it.to, colors.tertiary, .46f) }
            selected?.let { fill(it, colors.primary, .52f) }
            hover?.let { fill(it, colors.primary, .38f) }
            king?.let {
                val middle = corner(it) + Offset(cell / 2, cell / 2)
                drawCircle(Brush.radialGradient(listOf(CHECK, CHECK.copy(alpha = .75f), Color.Transparent), middle, cell * .72f), cell * .72f, middle, .55f + .4f * pulse)
            }
            for (index in 0..7) {
                val file = measurer.measure(('a' + if (whiteBelow) index else 7 - index).toString(), label)
                val rank = measurer.measure((if (whiteBelow) 8 - index else index + 1).toString(), label)
                // Written in the colour of the other kind of square.
                drawText(file, if (index % 2 == 0) squares.light else squares.dark, Offset((index + 1) * cell - file.size.width - cell * .07f, 8 * cell - file.size.height - cell * .02f))
                drawText(rank, if (index % 2 == 0) squares.dark else squares.light, Offset(cell * .07f, index * cell + cell * .02f))
            }
            for (square in targets) {
                val middle = corner(square) + Offset(cell / 2, cell / 2)
                val takes = position[square] != null || square == position.enPassant && position[selected ?: 0]?.kind == PieceKind.PAWN
                if (takes) drawCircle(colors.primary, cell * .43f, middle, .75f, Stroke(cell * .09f))
                else drawCircle(colors.primary, cell * .15f, middle, .7f)
            }
        }

        val moved = game.lastMove?.to
        for (piece in remember(game) { game.placedPieces() }) key(piece.id) {
            val shown = pending?.takeIf { it.first == piece.square }?.second ?: piece.square
            val finger = held?.takeIf { selected == piece.square }
            GlidingPiece(piece, boardCell(shown, whiteBelow).let { (column, row) -> Offset(column * cell, row * cell) }, finger, cell,
                Modifier.size(cellDp).zIndex(if (finger != null) 3f else if (piece.square == moved) 2f else 1f))
        }
        CaptureBurst(game, whiteBelow, cell, Modifier.fillMaxSize().zIndex(4f))
        ui.hint?.let { hint -> Canvas(Modifier.fillMaxSize().zIndex(4f)) { hintArrow(hint, whiteBelow, cell, colors.tertiary, pulse) } }

        // For screen readers: names and actions without catching any touches.
        for (square in 0..63) {
            val (column, row) = boardCell(square, whiteBelow)
            val piece = position[square]
            val name = Squares.name(square)
            val text = if (piece == null) name else stringResource(R.string.chess_square, name, stringResource(piece.kind.label), stringResource(if (piece.white) R.string.chess_white else R.string.chess_black))
            Box(Modifier.offset(cellDp * column, cellDp * row).size(cellDp).semantics {
                contentDescription = text
                if (canMove) onClick { tap(square); true }
            })
        }
    }
}

private val CHECK = Color(0xFFE53935)

@Composable
private fun GlidingPiece(piece: PlacedPiece, home: Offset, finger: Offset?, cell: Float, modifier: Modifier) {
    val place = remember { Animatable(home, Offset.VectorConverter) }
    var wasHeld by remember { mutableStateOf<Offset?>(null) }
    if (finger != null) wasHeld = finger
    LaunchedEffect(home, finger == null) {
        if (finger != null) return@LaunchedEffect
        // A dropped piece slides from the finger, any other one from its old square.
        wasHeld?.let { place.snapTo(it - Offset(cell / 2, cell * .8f)) }
        val dropped = wasHeld != null
        wasHeld = null
        place.animateTo(home, if (dropped) spring(.8f, Spring.StiffnessMedium) else tween(300, easing = FastOutSlowInEasing))
    }
    val lifted by animateFloatAsState(if (finger != null) 1f else 0f, spring(.6f, Spring.StiffnessMedium), label = "Lifted piece")
    val shape = remember { Animatable(1f) }
    LaunchedEffect(piece.kind) {
        if (piece.kind == PieceKind.PAWN || piece.id !in 8..15 && piece.id !in 48..55) return@LaunchedEffect
        // A pawn has just become something greater.
        shape.snapTo(.3f)
        shape.animateTo(1f, spring(.4f, Spring.StiffnessLow))
    }
    Canvas(modifier.graphicsLayer {
        // Above the finger, so it can be seen.
        val at = finger?.let { it - Offset(cell / 2, cell * .8f) } ?: place.value
        translationX = at.x; translationY = at.y
        scaleX = shape.value * (1.04f + .3f * lifted); scaleY = scaleX
    }) { drawChessPiece(piece.kind, piece.white, 1 + .35f * lifted) }
}

/** A capture to celebrate: where, the colour of the taken piece, and the number of the move. */
internal data class CaptureSparks(val square: Int, val white: Boolean, val move: Int)

/**
 * The sparks to show once [game] is on the board, which showed [shown] moves before. Only a move that was just
 * made starts new ones. A quiet answer keeps the running ones, so they always play to the end.
 */
internal fun nextBurst(running: CaptureSparks?, shown: Int, game: ChessGame): CaptureSparks? {
    val move = game.lastMove?.takeIf { game.moves.size == shown + 1 } ?: return null
    val before = game.positions[game.positions.size - 2]
    return if (before.isCapture(move)) CaptureSparks(move.to, !before.whiteToMove, game.moves.size) else running
}

/** Sparks in the colour of the piece that was taken. */
@Composable
private fun CaptureBurst(game: ChessGame, whiteBelow: Boolean, cell: Float, modifier: Modifier) {
    var shown by remember { mutableStateOf(game.moves.size) }
    var burst by remember { mutableStateOf<CaptureSparks?>(null) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(game) {
        burst = if (game.moves.size == shown) burst else nextBurst(burst, shown, game)
        shown = game.moves.size
    }
    // Its own effect: the next move must not stop it halfway.
    LaunchedEffect(burst) {
        if (burst == null) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(620, delayMillis = 170, easing = LinearOutSlowInEasing))
    }
    val spark = MaterialTheme.colorScheme.tertiary
    Canvas(modifier) {
        val (square, white) = burst ?: return@Canvas
        val at = progress.value
        if (at <= 0f || at >= 1f) return@Canvas
        val (column, row) = boardCell(square, whiteBelow)
        val middle = Offset((column + .5f) * cell, (row + .5f) * cell)
        drawCircle(spark, cell * (.3f + .65f * at), middle, .8f * (1 - at), Stroke(cell * .1f * (1 - at)))
        repeat(12) { index ->
            val angle = index * PI / 6 + square
            val far = cell * (.25f + (.75f + .25f * (index % 3)) * at)
            val color = if (index % 3 == 0) spark else if (white) Color(0xFFF7F0E0) else Color(0xFF3B3F55)
            drawCircle(color, cell * .085f * (1 - at), middle + Offset((cos(angle) * far).toFloat(), (sin(angle) * far).toFloat() + cell * .3f * at * at), 1 - at)
        }
    }
}

private fun DrawScope.hintArrow(move: ChessMove, whiteBelow: Boolean, cell: Float, color: Color, pulse: Float) {
    fun middle(square: Int) = boardCell(square, whiteBelow).let { (column, row) -> Offset((column + .5f) * cell, (row + .5f) * cell) }
    val from = middle(move.from)
    val to = middle(move.to)
    val way = to - from
    val step = way / way.getDistance()
    val side = Offset(-step.y, step.x)
    val neck = to - step * (cell * .42f)
    val alpha = .65f + .3f * pulse
    drawLine(color, from + step * (cell * .2f), neck, cell * .17f, StrokeCap.Round, alpha = alpha)
    drawPath(Path().apply {
        val tip = to + step * (cell * .06f)
        moveTo(tip.x, tip.y)
        (neck + side * (cell * .26f)).let { lineTo(it.x, it.y) }
        (neck - side * (cell * .26f)).let { lineTo(it.x, it.y) }
        close()
    }, color, alpha)
}

internal val PieceKind.label: Int
    get() = when (this) {
        PieceKind.PAWN -> R.string.chess_pawn
        PieceKind.KNIGHT -> R.string.chess_knight
        PieceKind.BISHOP -> R.string.chess_bishop
        PieceKind.ROOK -> R.string.chess_rook
        PieceKind.QUEEN -> R.string.chess_queen
        PieceKind.KING -> R.string.chess_king
    }
