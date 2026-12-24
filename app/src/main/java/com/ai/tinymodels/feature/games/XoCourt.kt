package com.ai.tinymodels.feature.games

import com.ai.tinymodels.core.ui.rememberHaptics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoMark

@Composable
internal fun XoCourt(
    board: XoBoard, canPlay: Boolean, onCell: (Int) -> Unit, modifier: Modifier, bestMove: Int? = null
) {
    val haptics = rememberHaptics()
    val colors = MaterialTheme.colorScheme
    val finish = remember(board.winningLine) { Animatable(0f) }
    LaunchedEffect(finish) { if (board.winningLine.isNotEmpty()) finish.animateTo(1f, tween(520)) }
    val shape = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(modifier.aspectRatio(1f), shape = shape, color = colors.surfaceContainer,
            border = BorderStroke(1.dp, colors.outlineVariant)) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
                colors.primary.copy(alpha = .09f), colors.surfaceContainer, colors.tertiary.copy(alpha = .08f)
            ))).drawBehind {
                val pitch = 10.dp.toPx()
                var y = pitch / 2
                while (y < size.height) {
                    var x = pitch / 2
                    while (x < size.width) {
                        drawCircle(colors.onSurface.copy(alpha = .13f), .55.dp.toPx(), Offset(x, y))
                        x += pitch
                    }
                    y += pitch
                }
            }.padding(12.dp)) {
                Canvas(Modifier.matchParentSize()) {
                    val step = size.width / 3
                    val grid = colors.onSurface.copy(alpha = .42f)
                    for (i in 1..2) {
                        val p = i * step
                        drawLine(grid, Offset(p, 0f), Offset(p, size.height), 1.3.dp.toPx())
                        drawLine(grid, Offset(0f, p), Offset(size.width, p), 1.3.dp.toPx())
                    }
                    val tick = 8.dp.toPx()
                    for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
                        val corner = Offset(x, y)
                        drawLine(colors.primary, corner, corner + Offset(if (x == 0f) tick else -tick, 0f), 2.dp.toPx())
                        drawLine(colors.primary, corner, corner + Offset(0f, if (y == 0f) tick else -tick), 2.dp.toPx())
                    }
                }
                Column(Modifier.fillMaxSize()) {
                    repeat(3) { row ->
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            repeat(3) { col ->
                                val index = row * 3 + col
                                val mark = board.cells[index]
                                val ink = if (mark == XoMark.X) colors.primary else colors.tertiary
                                val last = board.moves.lastOrNull() == '0' + index
                                val tint by animateColorAsState(
                                    ink.copy(alpha = when {
                                        index in board.winningLine -> .17f
                                        last -> .085f
                                        else -> 0f
                                    }), label = "Move emphasis"
                                )
                                val label = stringResource(R.string.xo_cell, index + 1, mark?.name ?: stringResource(R.string.xo_empty_cell))
                                Box(Modifier.weight(1f).fillMaxHeight().background(tint)
                                    .then(if (index == bestMove) Modifier.padding(5.dp).background(colors.tertiary.copy(alpha = .16f), RoundedCornerShape(12.dp))
                                        .border(2.dp, colors.tertiary, RoundedCornerShape(12.dp)) else Modifier)
                                    .clickable(enabled = canPlay && index in board.availableMoves) {
                                        haptics.tick()
                                        onCell(index)
                                    }
                                    .semantics { contentDescription = label }) {
                                    Text((index + 1).toString(), Modifier.align(Alignment.TopStart)
                                        .padding(start = 6.dp, top = 3.dp).clearAndSetSemantics {},
                                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant)
                                    val progress by animateFloatAsState(if (mark == null) 0f else 1f, tween(380), label = "Draw mark")
                                    Canvas(Modifier.fillMaxSize()) {
                                        if (mark != null) drawMark(mark, center, size.minDimension * .63f, ink, progress)
                                        if (last) drawCircle(ink, 2.dp.toPx(), Offset(size.width - 8.dp.toPx(), 8.dp.toPx()))
                                    }
                                }
                            }
                        }
                    }
                }
                if (board.winningLine.isNotEmpty()) Canvas(Modifier.matchParentSize()) {
                    fun point(cell: Int) = Offset((cell % 3 + .5f) * size.width / 3, (cell / 3 + .5f) * size.height / 3)
                    val start = point(board.winningLine.first())
                    val end = point(board.winningLine.last())
                    val extension = (end - start) * .12f
                    val from = start - extension
                    val to = from + (end + extension - from) * finish.value
                    drawLine(colors.surface, from, to, 5.dp.toPx(), StrokeCap.Round)
                    drawLine(colors.onSurface, from, to, 2.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}
