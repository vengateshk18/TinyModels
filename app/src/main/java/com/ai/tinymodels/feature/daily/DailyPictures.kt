package com.ai.tinymodels.feature.daily

import com.ai.tinymodels.domain.daily.DailyPuzzle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.ai.tinymodels.core.ui.theme.colorSchemeFor
import com.ai.tinymodels.core.ui.tiny.TinyColors
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.drawTiny
import com.ai.tinymodels.core.ui.tiny.tinyPose
import com.ai.tinymodels.domain.games.ConnectFourBoard
import com.ai.tinymodels.domain.games.chess.ChessPosition
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.feature.games.ChessColors
import com.ai.tinymodels.feature.games.boardCell
import com.ai.tinymodels.feature.games.drawChessPiece

/**
 * The wide pictures of the daily notifications: today's real puzzle with the user's own Tiny beside it. They are drawn
 * here, so nothing is loaded and every day looks different. A picture shows no more than the puzzle does.
 */
internal object DailyPictures {
    private const val WIDTH = 800
    private const val HEIGHT = 400
    /** The moment of Tiny's movement that is shown. */
    private const val STILL_MS = 900L

    fun connectFour(settings: AppSettings, board: ConnectFourBoard): Bitmap = picture(settings, TinyMood.CURIOUS) { colors ->
        // Seven by six, a little wider than high.
        val pitch = 46f
        val at = Offset(36f, 40f)
        val whole = Size(pitch * ConnectFourBoard.COLUMNS + 24f, pitch * ConnectFourBoard.ROWS + 24f)
        drawRoundRect(Color.Black.copy(alpha = .18f), at + Offset(0f, 8f), whole, CornerRadius(30f))
        drawRoundRect(colors.primary, at, whole, CornerRadius(30f))
        for (column in 0 until ConnectFourBoard.COLUMNS) for (row in 0 until ConnectFourBoard.ROWS) {
            val ink = when (board.owner(column, row)) { true -> RED; false -> GOLD; null -> colors.surface }
            drawCircle(ink, pitch * .4f, at + Offset(12f + pitch * (column + .5f), 12f + pitch * (ConnectFourBoard.ROWS - row - .5f)))
        }
    }

    fun chess(settings: AppSettings, position: ChessPosition): Bitmap = picture(settings, TinyMood.THINKING) { scheme ->
        val side = 336f
        val at = Offset(40f, 32f)
        val cell = side / 8
        val colors = ChessColors.of(scheme)
        drawRoundRect(Color.Black.copy(alpha = .18f), at + Offset(0f, 8f), Size(side, side), CornerRadius(20f))
        clipPath(Path().apply { addRoundRect(RoundRect(Rect(at, Size(side, side)), CornerRadius(20f))) }) {
            for (square in 0..63) {
                val (column, row) = boardCell(square, position.whiteToMove)
                val corner = at + Offset(column * cell, row * cell)
                drawRect(if ((column + row) % 2 == 0) colors.light else colors.dark, corner, Size(cell, cell))
                position[square]?.let { piece ->
                    inset(corner.x, corner.y, size.width - corner.x - cell, size.height - corner.y - cell) { drawChessPiece(piece.kind, piece.white) }
                }
            }
        }
    }

    /** Six rows to fill, the first one waiting. */
    fun word(settings: AppSettings): Bitmap = picture(settings, TinyMood.CHEER) { colors ->
        val tile = 62f
        val gap = 10f
        val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD; textSize = 40f; textAlign = Paint.Align.CENTER; color = colors.onPrimary.toArgb()
        }
        for (row in 0..3) for (column in 0..4) {
            val at = Offset(40f + column * (tile + gap), 60f + row * (tile + gap))
            drawRoundRect(if (row == 0) colors.primary else colors.surface.copy(alpha = .75f - row * .12f), at, Size(tile, tile), CornerRadius(14f))
            if (row == 0) drawContext.canvas.nativeCanvas.drawText("?", at.x + tile / 2, at.y + tile / 2 + 14f, letter)
        }
    }

    /** [cover] is the picture from the papers list. Without one a plain page stands there. */
    fun papers(settings: AppSettings, cover: Bitmap?): Bitmap = picture(settings, TinyMood.READING) { colors ->
        val page = Size(300f, 336f)
        val at = Offset(66f, 36f)
        rotate(-4f, at + Offset(page.width / 2, page.height / 2)) {
            drawRoundRect(Color.Black.copy(alpha = .2f), at + Offset(0f, 9f), page, CornerRadius(18f))
            drawRoundRect(Color.White, at, page, CornerRadius(18f))
            if (cover != null) {
                // A cover from graphics memory cannot be drawn here as it is.
                val image = (if (cover.config == Bitmap.Config.HARDWARE) cover.copy(Bitmap.Config.ARGB_8888, false) else cover).asImageBitmap()
                // Fills the page from its top edge.
                val scale = maxOf(page.width / image.width, page.height / image.height)
                val part = IntSize((page.width / scale).toInt().coerceIn(1, image.width), (page.height / scale).toInt().coerceIn(1, image.height))
                clipPath(Path().apply { addRoundRect(RoundRect(Rect(at, page), CornerRadius(18f))) }) {
                    drawImage(image, IntOffset((image.width - part.width) / 2, 0), part, IntOffset(at.x.toInt(), at.y.toInt()),
                        IntSize(page.width.toInt(), page.height.toInt()), filterQuality = FilterQuality.High)
                }
            } else {
                drawRoundRect(colors.primary, at + Offset(36f, 40f), Size(228f, 22f), CornerRadius(11f))
                drawRoundRect(colors.primary, at + Offset(36f, 74f), Size(150f, 22f), CornerRadius(11f))
                for (line in 0..7) drawRoundRect(Color(0xFFD3D6E2), at + Offset(36f, 124f + line * 24f), Size(if (line % 4 == 3) 140f else 228f, 9f), CornerRadius(5f))
            }
        }
    }

    private fun picture(settings: AppSettings, mood: TinyMood, scene: DrawScope.(ColorScheme) -> Unit): Bitmap {
        val colors = colorSchemeFor(settings.appTheme, darkTheme = false)
        val image = ImageBitmap(WIDTH, HEIGHT)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(WIDTH.toFloat(), HEIGHT.toFloat())) {
            drawRect(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer)))
            drawCircle(colors.surface.copy(alpha = .35f), 210f, Offset(610f, 210f))
            inset(430f, 26f, 10f, 14f) {
                drawTiny(tinyPose(mood, STILL_MS), settings.tiny, TinyColors.of(colors, settings.tiny.shell), STILL_MS, mood.effect, 1f, headOnly = false)
            }
            scene(colors)
        }
        return image.asAndroidBitmap()
    }

    private val RED = Color(0xFFE55B60)
    private val GOLD = Color(0xFFFFC857)
}

@Preview(widthDp = 420, heightDp = 880)
@Composable
private fun DailyPicturesPreview() = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val settings = AppSettings()
    listOf(
        DailyPictures.papers(settings, null), DailyPictures.connectFour(settings, DailyPuzzle("3342253324", 2).board()),
        DailyPictures.chess(settings, ChessPosition.fromFen("r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5Q2/PPPP1PPP/RNB1K1NR w KQkq - 2 3")), DailyPictures.word(settings)
    ).forEach { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth()) }
}
