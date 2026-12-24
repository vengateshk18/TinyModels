package com.ai.tinymodels.feature.games

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.Canvas
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.domain.games.chess.Squares
import kotlin.math.abs

/** A piece on the board. [id] stays the same for the whole game, so it can glide from square to square. */
internal data class PlacedPiece(val id: Int, val kind: PieceKind, val white: Boolean, val square: Int)

/** Follows every piece from the start of the game to where it stands now. */
internal fun ChessGame.placedPieces(): List<PlacedPiece> {
    val pieces = LinkedHashMap<Int, PlacedPiece>()
    for (square in 0..63) positions.first()[square]?.let { pieces[square] = PlacedPiece(square, it.kind, it.white, square) }
    moves.forEachIndexed { index, move ->
        val before = positions[index]
        val piece = pieces.remove(move.from) ?: return@forEachIndexed
        if (before[move.to] == null && before.isCapture(move)) pieces.remove(Squares.of(Squares.file(move.to), Squares.rank(move.from)))
        pieces[move.to] = piece.copy(square = move.to, kind = move.promotion ?: piece.kind)
        if (piece.kind == PieceKind.KING && abs(move.to - move.from) == 2) {
            val right = move.to > move.from
            val corner = if (right) move.to + 1 else move.to - 2
            val beside = if (right) move.to - 1 else move.to + 1
            pieces.remove(corner)?.let { pieces[beside] = it.copy(square = beside) }
        }
    }
    return pieces.values.sortedBy { it.id }
}

/** Column and row on the screen, counted from the top left corner. */
internal fun boardCell(square: Int, whiteBelow: Boolean): Pair<Int, Int> =
    if (whiteBelow) Squares.file(square) to 7 - Squares.rank(square) else 7 - Squares.file(square) to Squares.rank(square)

internal fun squareAt(column: Int, row: Int, whiteBelow: Boolean): Int =
    if (whiteBelow) Squares.of(column, 7 - row) else Squares.of(7 - column, row)

/** The board in the colours of the chosen theme. Pieces of both sides stay readable on both squares. */
internal class ChessColors(val light: Color, val dark: Color) {
    companion object {
        fun of(scheme: ColorScheme): ChessColors =
            if (scheme.surface.luminance() < .3f) ChessColors(
                lerp(lerp(scheme.primary, Color.White, .52f), Color(0xFFC9CCD6), .35f), lerp(lerp(scheme.primary, Color(0xFF1B1D2A), .38f), Color(0xFF5A5F73), .30f)
            ) else ChessColors(
                lerp(lerp(scheme.primary, Color.White, .86f), Color(0xFFF4F1EA), .35f), lerp(lerp(scheme.primary, Color.White, .40f), Color(0xFF8F95A8), .30f)
            )
    }
}

/** Our own set of pieces, each drawn in a square of 100 by 100. */
private class PieceShape(filled: List<String>, lines: List<String>, val dots: List<Triple<Float, Float, Float>>) {
    val filled: List<Path> = filled.map(::parse)
    val lines: List<Path> = lines.map(::parse)
    private fun parse(data: String) = PathParser().parsePathString(data).toPath()
}

private fun base(left: Float): String {
    val right = 100 - left
    return "M$left 86 C$left 79 ${left + 5} 77 ${left + 11} 77 L${right - 11} 77 C${right - 5} 77 $right 79 $right 86 L$right 88.5 " +
        "C$right 90 ${right - 1} 91 ${right - 2.5f} 91 L${left + 2.5f} 91 C${left + 1} 91 $left 90 $left 88.5 Z"
}

private fun ball(x: Float, y: Float, r: Float): String {
    val k = r * .56f
    return "M$x ${y - r} C${x + k} ${y - r} ${x + r} ${y - k} ${x + r} $y C${x + r} ${y + k} ${x + k} ${y + r} $x ${y + r} " +
        "C${x - k} ${y + r} ${x - r} ${y + k} ${x - r} $y C${x - r} ${y - k} ${x - k} ${y - r} $x ${y - r} Z"
}

private const val KNIGHT_HEAD = "M31 78 C30 66 36 58.5 45 51.5 C40 52.5 36 54 33.5 57.5 C31.5 60.5 27.5 61.5 24 59.5 C19.5 57 18 52 20.5 47.5 C25.5 40.5 27 33.5 31 27 " +
    "C32.5 24.5 34 22.5 36 20.8 L35 11.5 C35 10.3 36.2 9.8 37.2 10.4 L45.5 15.8 C64 15 77 29.5 77 51 C77 61.5 74.5 70 70.5 78 Z"

/** Chess in one colour, for lists. */
internal val KnightIcon: ImageVector by lazy {
    ImageVector.Builder("Knight", 24.dp, 24.dp, 100f, 100f)
        .addPath(PathParser().parsePathString(KNIGHT_HEAD).toNodes(), fill = SolidColor(Color.Black))
        .addPath(PathParser().parsePathString(base(21f)).toNodes(), fill = SolidColor(Color.Black)).build()
}

private const val SKIRT = "M35 62 C36.5 69 34.5 74 29.5 77.5 L70.5 77.5 C65.5 74 63.5 69 65 62 Z"
private const val BELT = "M30.5 59.5 C30.5 56.7 32.3 55.5 35 55.5 L65 55.5 C67.7 55.5 69.5 56.7 69.5 59.5 C69.5 62.3 67.7 63.5 65 63.5 L35 63.5 C32.3 63.5 30.5 62.3 30.5 59.5 Z"

private val SHAPES: Map<PieceKind, PieceShape> by lazy {
    mapOf(
        PieceKind.PAWN to PieceShape(
            listOf(
                "M41.5 50 C42 63 38 71 31 77.5 L69 77.5 C62 71 58 63 58.5 50 Z", base(25f),
                "M36.5 47.5 C36.5 44.5 39 43.5 42 43.5 L58 43.5 C61 43.5 63.5 44.5 63.5 47.5 C63.5 50.5 61 51.5 58 51.5 L42 51.5 C39 51.5 36.5 50.5 36.5 47.5 Z",
                ball(50f, 30.2f, 13.8f)
            ), emptyList(), emptyList()
        ),
        PieceKind.ROOK to PieceShape(
            listOf(
                "M37.5 41 L62.5 41 C62.5 56 65 68 70 77.5 L30 77.5 C35 68 37.5 56 37.5 41 Z", base(21f),
                "M28.5 17.5 C28.5 16 29.5 15 31 15 L37 15 C38 15 38.8 15.8 38.8 16.8 L38.8 22 L45 22 L45 16.8 C45 15.8 45.8 15 46.8 15 L53.2 15 " +
                    "C54.2 15 55 15.8 55 16.8 L55 22 L61.2 22 L61.2 16.8 C61.2 15.8 62 15 63 15 L69 15 C70.5 15 71.5 16 71.5 17.5 L71.5 33 " +
                    "C71.5 36 70 37.5 68 38.8 L64.5 41.2 C63.5 42 62.5 42.3 61 42.3 L39 42.3 C37.5 42.3 36.5 42 35.5 41.2 L32 38.8 C30 37.5 28.5 36 28.5 33 Z"
            ), listOf("M31 33 L69 33", "M36 69 L64 69"), emptyList()
        ),
        PieceKind.KNIGHT to PieceShape(
            listOf(
                KNIGHT_HEAD, base(21f)
            ),
            listOf("M49 21 C61 25.5 68 36.5 67.5 51 C67.3 58.5 66 64 63.5 69.5", "M45 51.5 C50 48 53.5 44 54.5 38.5"),
            listOf(Triple(39.5f, 31f, 3.1f), Triple(25.8f, 51.5f, 1.9f))
        ),
        PieceKind.BISHOP to PieceShape(
            listOf(
                "M42 58 C42.5 67 38.5 73 31.5 77.5 L68.5 77.5 C61.5 73 57.5 67 58 58 Z", base(23f),
                "M50 17.5 C61 24 68.5 34.5 66.5 44.5 C65.3 50.5 59.5 54 50 54 C40.5 54 34.7 50.5 33.5 44.5 C31.5 34.5 39 24 50 17.5 Z",
                "M36.5 55.8 C36.5 53 38.5 51.8 41.5 51.8 L58.5 51.8 C61.5 51.8 63.5 53 63.5 55.8 C63.5 58.6 61.5 59.8 58.5 59.8 L41.5 59.8 C38.5 59.8 36.5 58.6 36.5 55.8 Z",
                ball(50f, 13.4f, 5.6f)
            ), listOf("M57.5 27.5 L49.5 40"), emptyList()
        ),
        PieceKind.QUEEN to PieceShape(
            listOf(SKIRT, base(20f), "M20.5 29.5 L32 57 L68 57 L79.5 29.5 L66 43.5 L64.8 21.5 L54.8 40.5 L50 17.5 L45.2 40.5 L35.2 21.5 L34 43.5 Z", BELT) +
                listOf(19.5f to 26.5f, 34.8f to 18f, 50f to 13.5f, 65.2f to 18f, 80.5f to 26.5f).map { (x, y) -> ball(x, y, 5f) },
            emptyList(), emptyList()
        ),
        PieceKind.KING to PieceShape(
            listOf(
                SKIRT, base(20f),
                "M46.6 7.5 C46.6 6.6 47.3 6 48.1 6 L51.9 6 C52.7 6 53.4 6.6 53.4 7.5 L53.4 12.3 L58.2 12.3 C59.1 12.3 59.7 12.9 59.7 13.8 L59.7 17.4 " +
                    "C59.7 18.3 59.1 18.9 58.2 18.9 L53.4 18.9 L53.4 30 L46.6 30 L46.6 18.9 L41.8 18.9 C40.9 18.9 40.3 18.3 40.3 17.4 L40.3 13.8 C40.3 12.9 40.9 12.3 41.8 12.3 L46.6 12.3 Z",
                "M50 33 C55 26.5 62.5 24.5 69 26.5 C76.5 28.8 80.5 36 78 43.5 C76.3 48.5 71.5 52 68 57 L32 57 C28.5 52 23.7 48.5 22 43.5 C19.5 36 23.5 28.8 31 26.5 C37.5 24.5 45 26.5 50 33 Z",
                BELT
            ), listOf("M50 34 L50 53"), emptyList()
        )
    )
}

private val WHITE_LINE = Color(0xFF54463A)
private val BLACK_LINE = Color(0xFF0E101B)
private val RIM = Color(0xFFAEB6D0)
private val WHITE_FILL = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE4D7BE)), Offset(22f, 8f), Offset(72f, 92f))
private val BLACK_FILL = Brush.linearGradient(listOf(Color(0xFF5B6078), Color(0xFF23263A)), Offset(22f, 8f), Offset(72f, 92f))

/** Dark pieces would vanish on a dark card. On the board the squares are light enough. */
internal fun needsRim(white: Boolean, background: Color): Boolean = !white && background.luminance() < .25f

/** [shadow] grows while the piece is held above the board. */
internal fun DrawScope.drawChessPiece(kind: PieceKind, white: Boolean, shadow: Float = 1f, rim: Boolean = false) {
    val shape = SHAPES.getValue(kind)
    val line = if (white) WHITE_LINE else BLACK_LINE
    scale(size.minDimension / 100f, Offset.Zero) {
        drawOval(Color.Black.copy(alpha = .26f / shadow), Offset(50 - 31 * shadow, 90.5f - 4.6f * shadow + 9 * (shadow - 1)), Size(62 * shadow, 9.2f * shadow))
        if (rim) for (part in shape.filled) drawPath(part, RIM, style = Stroke(8.5f, join = StrokeJoin.Round))
        for (part in shape.filled) {
            drawPath(part, if (white) WHITE_FILL else BLACK_FILL)
            drawPath(part, line, style = Stroke(3.3f, join = StrokeJoin.Round))
        }
        for (part in shape.lines) drawPath(part, line, alpha = if (white) .75f else .95f, style = Stroke(2.8f, cap = StrokeCap.Round))
        for ((x, y, r) in shape.dots) drawCircle(if (white) line else Color(0xFFE9ECF8), r, Offset(x, y))
    }
}

/** A single piece for buttons, lists and posters. */
@Composable
internal fun ChessPieceIcon(kind: PieceKind, white: Boolean, modifier: Modifier = Modifier) {
    val rim = needsRim(white, MaterialTheme.colorScheme.surface)
    Canvas(modifier) { drawChessPiece(kind, white, rim = rim) }
}
