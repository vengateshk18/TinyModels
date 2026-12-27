package com.ai.tinymodels.feature.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.inset
import com.ai.tinymodels.domain.games.chess.PieceKind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.core.ui.rememberDecorLoop
import com.ai.tinymodels.domain.games.XoMark

private val DiscRed = Color(0xFFE55B60)
private val DiscGold = Color(0xFFFFC857)

/** Native vector artwork, never a bitmap snapshot of the design. No per-tile infinite clocks. */
@Composable
internal fun GameIllustration(tile: GameTile, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    when (tile) {
        GameTile.CHESS -> ChessPoster(modifier)
        GameTile.XO, GameTile.CONNECT_FOUR, GameTile.PAPER_QUIZ ->
            Canvas(modifier) {
                val s = size.minDimension
                when (tile) {
                    GameTile.XO -> rotate(-8f, center) {
                        xoBoard(center, s * .8f, c.primary, c.primaryContainer, DiscRed)
                    }
                    GameTile.CONNECT_FOUR -> rotate(-8f, center) {
                        fourBoard(center, s * .78f, c.primary, c.surface)
                    }
                    else -> paperArt(c.primary, c.primaryContainer, c.onPrimaryContainer, c.tertiary)
                }
            }
        GameTile.WORDS -> WordArtwork(modifier)
        GameTile.RIDDLES -> Box(modifier, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension * .34f
                drawCircle(c.tertiaryContainer, r, center)
                for (i in 0..5) rotate(i * 60f, center) {
                    drawLine(c.tertiary, center - Offset(0f, r * 1.08f), center - Offset(0f, r * 1.27f),
                        r * .085f, StrokeCap.Round)
                }
            }
            Icon(Icons.Filled.Lightbulb, null, Modifier.size(46.dp), tint = c.onTertiaryContainer)
        }
        GameTile.TWENTY_QUESTIONS -> Box(modifier, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val s = size.minDimension
                drawRoundRect(c.secondaryContainer, Offset(center.x - s * .38f, center.y - s * .29f),
                    Size(s * .65f, s * .48f), CornerRadius(s * .18f))
                drawRoundRect(c.primaryContainer, Offset(center.x - s * .02f, center.y + s * .02f),
                    Size(s * .39f, s * .26f), CornerRadius(s * .13f))
            }
            Icon(Icons.Filled.QuestionAnswer, null, Modifier.size(48.dp), tint = c.onSecondaryContainer)
        }
    }
}

@Composable
internal fun WordArtwork(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 112.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            "WORDS".forEachIndexed { index, letter ->
                val fill = when (index % 3) {
                    0 -> colors.primaryContainer
                    1 -> colors.tertiaryContainer
                    else -> colors.secondaryContainer
                }
                val ink = when (index % 3) {
                    0 -> colors.onPrimaryContainer
                    1 -> colors.onTertiaryContainer
                    else -> colors.onSecondaryContainer
                }
                Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(5.dp)).background(fill),
                    contentAlignment = Alignment.Center) {
                    Text(letter.toString(), color = ink, style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

/** The art represents the available games, not which puzzle is scheduled today. */
@Composable
internal fun ChallengeArtwork(modifier: Modifier = Modifier, animate: Boolean = true) {
    val c = MaterialTheme.colorScheme
    val phase = if (animate) rememberDecorLoop(2400, reverse = true) else null
    Canvas(modifier) {
        val s = size.minDimension
        val swing = (phase?.value ?: .5f) - .5f
        val left = Offset(center.x - s * .24f, center.y - s * .07f)
        val right = Offset(center.x + s * .25f, center.y - s * .05f)
        rotate(-15f + 10f * swing, left) {
            fourBoard(left, s * .56f, c.primary, c.surface)
        }
        rotate(12f - 10f * swing, right) {
            xoBoard(right, s * .5f, c.tertiary, c.tertiaryContainer, DiscRed)
        }
        drawCircle(DiscGold, s * .07f, Offset(center.x + s * .29f, center.y + s * .34f))
        drawCircle(DiscRed, s * .07f, Offset(center.x + s * .13f, center.y + s * .31f))
        val knight = s * .52f
        val x = center.x - knight * .6f
        val y = center.y + s * .48f - knight
        inset(x, y, size.width - x - knight, size.height - y - knight) {
            drawChessPiece(PieceKind.KNIGHT, white = true, rim = true)
        }
    }
}

private fun DrawScope.fourBoard(at: Offset, side: Float, board: Color, empty: Color) {
    val top = at - Offset(side / 2, side / 2)
    drawRoundRect(lerp(board, Color.Black, .2f), top + Offset(0f, side * .035f),
        Size(side, side), CornerRadius(side * .15f))
    drawRoundRect(board, top, Size(side, side), CornerRadius(side * .15f))
    val pitch = side / 4.4f
    for (row in 0..3) for (col in 0..3) {
        val ink = when {
            col == 2 && row > 0 -> DiscRed
            (row == 3 && (col == 1 || col == 3)) || (row == 2 && col == 3) -> DiscGold
            else -> empty
        }
        drawCircle(ink, pitch * .36f, top + Offset(pitch * (.7f + col), pitch * (.7f + row)))
    }
}

private fun DrawScope.xoBoard(at: Offset, side: Float, ink: Color, background: Color, mark: Color) {
    val top = at - Offset(side / 2, side / 2)
    drawRoundRect(lerp(background, Color.Black, .16f), top + Offset(0f, side * .035f),
        Size(side, side), CornerRadius(side * .16f))
    drawRoundRect(background, top, Size(side, side), CornerRadius(side * .16f))
    for (fraction in listOf(.35f, .65f)) {
        drawLine(ink, top + Offset(side * fraction, side * .13f),
            top + Offset(side * fraction, side * .87f), side * .027f, StrokeCap.Round)
        drawLine(ink, top + Offset(side * .13f, side * fraction),
            top + Offset(side * .87f, side * fraction), side * .027f, StrokeCap.Round)
    }
    drawMark(XoMark.X, top + Offset(side * .2f, side * .2f), side * .14f, ink)
    drawMark(XoMark.O, top + Offset(side * .8f, side * .2f), side * .15f, mark)
    drawMark(XoMark.O, top + Offset(side * .2f, side * .8f), side * .15f, mark)
    drawMark(XoMark.X, top + Offset(side * .8f, side * .8f), side * .14f, ink)
}

private fun DrawScope.paperArt(primary: Color, paper: Color, ink: Color, check: Color) {
    val s = size.minDimension
    val p = center - Offset(s * .32f, s * .39f)
    rotate(-11f, center) {
        drawRoundRect(primary.copy(alpha = .8f), p, Size(s * .65f, s * .78f), CornerRadius(s * .06f))
    }
    rotate(7f, center) {
        drawRoundRect(paper, p, Size(s * .65f, s * .78f), CornerRadius(s * .06f))
        for (i in 0..2) {
            val a = p + Offset(s * .13f, s * (.22f + .18f * i))
            drawLine(check, a, a + Offset(s * .055f, s * .045f), s * .035f, StrokeCap.Round)
            drawLine(check, a + Offset(s * .055f, s * .045f), a + Offset(s * .13f, -s * .045f), s * .035f, StrokeCap.Round)
            drawLine(ink.copy(alpha = .65f), a + Offset(s * .21f, 0f), a + Offset(s * .42f, 0f), s * .025f, StrokeCap.Round)
        }
    }
}
