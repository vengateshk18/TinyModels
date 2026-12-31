package com.ai.tinymodels.feature.home

import com.ai.tinymodels.domain.model.TinyMotion
import com.ai.tinymodels.core.ui.tiny.LocalTinyLook
import com.ai.tinymodels.core.ui.rememberDecorLoop
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.games.XoMark
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.domain.tiny.TinyAction
import com.ai.tinymodels.domain.tiny.TinyLine
import com.ai.tinymodels.feature.daily.DailyChallengeViewModel
import com.ai.tinymodels.feature.games.drawChessPiece
import com.ai.tinymodels.feature.games.drawMark
import com.ai.tinymodels.feature.games.needsRim
import com.ai.tinymodels.feature.tiny.text
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val HERO_TINY = "hero"
private const val ORBIT_MS = 16_000
private val DOT_SIZES = listOf(3.2f, 2.2f, 2.6f, 3f)
private val TWO_LINES = 60.dp
private val CARD = RoundedCornerShape(28.dp)
private val RED = Color(0xFFE53935)
private val YELLOW = Color(0xFFFFC107)

/** The first card on an upright phone: Tiny beside a question, and four ways to begin. */
@Composable
internal fun PhoneHero(
    showTiny: Boolean, hot: Boolean, batteryLow: Boolean, canPaint: Boolean, webSearch: Boolean, shortcutsPerRow: Int,
    onNewChat: () -> Unit, onVoice: () -> Unit, onDocuments: () -> Unit, onWebSearch: () -> Unit, onAction: (TinyAction) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val fill = Brush.verticalGradient(listOf(lerp(colors.primaryContainer, colors.surface, .28f), colors.primaryContainer))
    Surface(Modifier.fillMaxWidth(), shape = CARD, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.background(fill).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showTiny) TinyGreeting(rememberTinyTalk(hot, batteryLow, canPaint, changes = true), onAction)
            else Text(
                stringResource(R.string.home_tiny_question), Modifier.padding(8.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black
            )
            val shortcuts = listOf(
                Shortcut(Icons.Outlined.ChatBubbleOutline, R.string.home_tile_chat, onNewChat),
                Shortcut(Icons.Filled.GraphicEq, R.string.home_tile_voice, onVoice),
                Shortcut(Icons.Filled.Description, R.string.documents_title, onDocuments),
                // The lock says that web search is off; it leads to the setting.
                Shortcut(if (webSearch) Icons.Filled.TravelExplore else Icons.Filled.Lock, R.string.home_chip_web, onWebSearch)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in shortcuts.chunked(shortcutsPerRow)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (shortcut in row) ShortcutTile(shortcut, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TinyGreeting(talk: TinyTalk, onAction: (TinyAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(
                stringResource(R.string.home_tiny_companion).uppercase(LocalConfiguration.current.locales[0]), maxLines = 1,
                style = MaterialTheme.typography.labelSmall.copy(color = colors.primary, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 11.sp, stepSize = .5.sp)
            )
            AnimatedContent(talk.line, transitionSpec = {
                (slideInVertically { it / 3 } + fadeIn(tween(320, 80))) togetherWith (slideOutVertically { -it / 3 } + fadeOut(tween(160))) using SizeTransform(clip = false)
            }, label = "What Tiny says") { line ->
                val action = line.action
                Row(
                    Modifier.fillMaxWidth().height(TWO_LINES).then(if (action == null) Modifier else Modifier.clickable(role = Role.Button) { onAction(action) }),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Always two lines at most, so the card keeps its height while the words change.
                    BasicText(
                        line.text(talk.streak), Modifier.weight(1f, fill = false).semantics {
                            heading()
                            // Read aloud only after a touch, not every time the words change by themselves.
                            if (talk.touched) liveRegion = LiveRegionMode.Polite
                        }, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.headlineSmall.copy(color = colors.onPrimaryContainer, fontWeight = FontWeight.Black, lineHeight = 1.2.em),
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 23.sp, stepSize = .5.sp)
                    )
                    if (action != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = colors.primary)
                }
            }
            Text(stringResource(R.string.home_tiny_question), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(148.dp), contentAlignment = Alignment.Center) {
            TinyOrbit(Modifier.matchParentSize())
            StageTiny(HERO_TINY, talk.mood, Modifier.size(140.dp).touchTiny(talk))
        }
    }
}

/** The ring around Tiny. It moves while Tiny does, and stands still when Tiny's movement is switched off. */
@Composable
private fun TinyOrbit(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val stage = LocalTinyStage.current
    val moving by remember(stage) { derivedStateOf { HERO_TINY in stage.moving } }
    val still = remember { mutableFloatStateOf(0f) }
    val turn = if (moving && LocalTinyLook.current.motion != TinyMotion.OFF) rememberDecorLoop(ORBIT_MS) else still
    // Its own layer, so only the ring is drawn again.
    Canvas(modifier.graphicsLayer { clip = false }) { orbit(color, turn.value) }
}

/** A thin path with a few dots on their way around, and three strokes that say hello. */
private fun DrawScope.orbit(color: Color, turn: Float) {
    rotate(orbitTilt(turn)) {
        val ring = Size(size.width * .98f, size.height * .80f)
        val corner = Offset((size.width - ring.width) / 2, (size.height - ring.height) / 2)
        drawOval(color.copy(alpha = .22f), corner, ring, style = Stroke(1.dp.toPx()))
        for ((way, radius) in orbitDots(turn).zip(DOT_SIZES)) {
            // Nearer at the bottom of the ring: a little larger and clearer.
            val near = (way.y + 1) / 2
            drawCircle(color.copy(alpha = .35f + .4f * near), radius.dp.toPx() * (.8f + .5f * near), center + Offset(way.x * ring.width / 2, way.y * ring.height / 2))
        }
    }
    greeting(Offset(size.width * .66f, size.height * .06f), size.width * .5f, color.copy(alpha = .6f))
}

/** Three short strokes beside a head. */
private fun DrawScope.greeting(at: Offset, span: Float, color: Color) {
    for ((index, angle) in listOf(-14f, 18f, 50f).withIndex()) {
        val turn = angle * PI.toFloat() / 180
        val way = Offset(sin(turn), -cos(turn))
        val from = at + Offset(span * .11f * index, span * .07f * index * index * .5f)
        drawLine(color, from, from + way * (span * if (index == 1) .19f else .15f), span * .045f, StrokeCap.Round)
    }
}

private class Shortcut(val icon: ImageVector, val label: Int, val onClick: () -> Unit)

@Composable
private fun ShortcutTile(shortcut: Shortcut, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(shortcut.onClick, modifier, shape = RoundedCornerShape(18.dp), color = colors.surface.copy(alpha = .5f), contentColor = colors.onPrimaryContainer) {
        Column(
            Modifier.heightIn(min = 72.dp).padding(horizontal = 6.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Icon(shortcut.icon, null, Modifier.size(26.dp), tint = colors.primary)
            // Words differ a lot in length between languages; a smaller word is better than a broken one.
            BasicText(
                stringResource(shortcut.label), maxLines = 1,
                style = MaterialTheme.typography.labelLarge.copy(color = colors.onPrimaryContainer, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = .5.sp)
            )
        }
    }
}

/** Making a picture and today's puzzle, as two tiles with a drawing each. [width] is the room both have together. */
@Composable
internal fun HomeTiles(showTiny: Boolean, width: Dp, inOneRow: Boolean, onCreateImage: (() -> Unit)?, onOpenChallenge: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showTiny) Text(
            stringResource(R.string.home_explore), Modifier.padding(horizontal = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black
        )
        val gap = 12.dp
        val pair = inOneRow && onCreateImage != null
        val art = (if (pair) (width - gap) / 2 else width).coerceAtMost(200.dp)
        if (pair) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            ImageTile(showTiny, art, Modifier.weight(1f).fillMaxHeight(), onCreateImage)
            ChallengeTile(art, Modifier.weight(1f).fillMaxHeight(), onOpenChallenge)
        } else {
            if (onCreateImage != null) ImageTile(showTiny, art, Modifier.fillMaxWidth(), onCreateImage)
            ChallengeTile(art, Modifier.fillMaxWidth(), onOpenChallenge)
        }
    }
}

@Composable
private fun ImageTile(showTiny: Boolean, art: Dp, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Tile(R.string.image_entry_studio, stringResource(R.string.home_tile_image_body), colors.secondaryContainer, colors.onSecondaryContainer, modifier, onClick) {
        Box(Modifier.size(art, art * .66f)) {
            Canvas(Modifier.matchParentSize()) {
                easel(if (showTiny) size.width * .735f else size.width * .5f)
                if (showTiny) greeting(Offset(size.width * .415f, size.height * .13f), size.width * .27f, colors.secondary)
            }
            if (showTiny) StageTiny("image", TinyMood.PAINTING, Modifier.align(Alignment.BottomStart).offset(x = -art * .04f).size(art * .64f))
        }
    }
}

@Composable
private fun ChallengeTile(art: Dp, modifier: Modifier, onOpen: () -> Unit, viewModel: DailyChallengeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val colors = MaterialTheme.colorScheme
    val board = colors.primary
    val container = colors.tertiaryContainer
    val body = stringResource(if (state.solved) R.string.daily_card_done else R.string.home_tile_challenge_body)
    Tile(R.string.home_tile_challenge, body, container, colors.onTertiaryContainer, modifier, onOpen) {
        Box(Modifier.size(art, art * .66f)) {
            Canvas(Modifier.matchParentSize()) { games(board, colors.tertiary, rim = needsRim(false, container)) }
            if (state.solved) Icon(Icons.Filled.CheckCircle, null, Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun Tile(title: Int, body: String, color: Color, ink: Color, modifier: Modifier, onClick: () -> Unit, drawing: @Composable () -> Unit) =
    Surface(onClick, modifier, shape = CARD, color = color, contentColor = ink) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(8.dp))
            drawing()
            Column(
                Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                Text(body, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
        }
    }

/** A finished picture on its stand. [x] is its middle. */
private fun DrawScope.easel(x: Float) {
    val h = size.height
    val wood = Color(0xFF9C6236); val dark = Color(0xFF7A4A26)
    drawOval(Color.Black.copy(alpha = .10f), Offset(x - h * .36f, h * .925f), Size(h * .72f, h * .06f))
    drawLine(dark, Offset(x, h * .12f), Offset(x, h * .90f), h * .045f, StrokeCap.Round)
    for (side in listOf(-1f, 1f)) drawLine(wood, Offset(x + side * h * .12f, h * .62f), Offset(x + side * h * .26f, h * .94f), h * .05f, StrokeCap.Round)
    rotate(3f, Offset(x, h * .45f)) {
        val sheet = Size(h * .62f, h * .54f)
        val at = Offset(x - sheet.width / 2, h * .17f)
        drawRoundRect(Color(0x22000000), at + Offset(h * .015f, h * .02f), sheet, CornerRadius(h * .03f))
        drawRoundRect(Color(0xFFFFFDF7), at, sheet, CornerRadius(h * .03f))
        clipRect(at.x + h * .05f, at.y + h * .05f, at.x + sheet.width - h * .05f, at.y + sheet.height - h * .05f) {
            drawRect(Color(0xFFE6F4FB), at, sheet)
            drawCircle(YELLOW, h * .055f, at + Offset(sheet.width * .72f, sheet.height * .33f))
            fun hill(from: Float, top: Float, to: Float, color: Color) = drawPath(Path().apply {
                moveTo(at.x + sheet.width * from, at.y + sheet.height); lineTo(at.x + sheet.width * (from + to) / 2, at.y + sheet.height * top)
                lineTo(at.x + sheet.width * to, at.y + sheet.height); close()
            }, color)
            hill(.32f, .46f, 1.12f, Color(0xFF63C6A0))
            hill(-.10f, .56f, .70f, Color(0xFF37A67F))
        }
        drawRoundRect(wood, Offset(x - h * .36f, at.y + sheet.height - h * .005f), Size(h * .72f, h * .05f), CornerRadius(h * .025f))
    }
}

/** Connect Four, tic-tac-toe and a knight: what the puzzles and games are about. */
private fun DrawScope.games(board: Color, accent: Color, rim: Boolean) {
    val w = size.width; val h = size.height
    drawOval(Color.Black.copy(alpha = .09f), Offset(w * .16f, h * .90f), Size(w * .70f, h * .08f))
    rotate(-12f, Offset(w * .32f, h * .47f)) {
        val side = h * .66f
        val at = Offset(w * .32f - side / 2, h * .47f - side / 2)
        drawRoundRect(lerp(board, Color.Black, .25f), at + Offset(0f, h * .025f), Size(side, side), CornerRadius(side * .16f))
        drawRoundRect(board, at, Size(side, side), CornerRadius(side * .16f))
        val pitch = side / 4.5f
        for (row in 0 until 4) for (column in 0 until 4) {
            val disc = when {
                row == column && row > 0 -> RED
                row == 3 && column == 1 || row == 3 && column == 2 || row == 2 && column == 3 -> YELLOW
                else -> Color(0xFFF7F4FF)
            }
            drawCircle(disc, pitch * .36f, at + Offset(pitch * (.75f + column), pitch * (.75f + row)))
        }
    }
    rotate(11f, Offset(w * .70f, h * .42f)) {
        val side = h * .56f
        val at = Offset(w * .70f - side / 2, h * .42f - side / 2)
        drawRoundRect(Color(0xFFE3CFA8), at + Offset(0f, h * .025f), Size(side, side), CornerRadius(side * .18f))
        drawRoundRect(Color(0xFFFFF6E2), at, Size(side, side), CornerRadius(side * .18f))
        val line = Color(0xFF6B5B95)
        for (t in listOf(.36f, .64f)) {
            drawLine(line, at + Offset(side * t, side * .13f), at + Offset(side * t, side * .87f), side * .025f, StrokeCap.Round)
            drawLine(line, at + Offset(side * .13f, side * t), at + Offset(side * .87f, side * t), side * .025f, StrokeCap.Round)
        }
        for ((mark, x, y) in listOf(Triple(XoMark.X, .22f, .22f), Triple(XoMark.O, .78f, .22f), Triple(XoMark.O, .22f, .78f), Triple(XoMark.X, .78f, .78f)))
            drawMark(mark, at + Offset(side * x, side * y), side * .17f, if (mark == XoMark.X) line else RED)
    }
    for ((x, y, color) in listOf(Triple(.79f, .85f, RED), Triple(.87f, .90f, YELLOW))) {
        val disc = Size(h * .19f, h * .10f)
        val at = Offset(w * x - disc.width / 2, h * y - disc.height / 2)
        drawOval(lerp(color, Color.Black, .25f), at + Offset(0f, h * .03f), disc)
        drawOval(color, at, disc)
    }
    val knight = h * .60f
    inset(w * .52f - knight / 2, h * .98f - knight, w - w * .52f - knight / 2, h * .02f) { drawChessPiece(PieceKind.KNIGHT, white = false, rim = rim) }
    sparkle(Offset(w * .52f, h * .09f), h * .085f, YELLOW)
    for ((x, start) in listOf(.10f to 110f, .90f to -50f)) for (step in 0..1) {
        val r = h * (.13f + .07f * step)
        val middle = Offset(w * x + (if (x < .5f) r * .6f else -r * .6f), h * .58f)
        drawArc(accent.copy(alpha = .45f), start, 80f, false, middle - Offset(r, r), Size(r * 2, r * 2), style = Stroke(h * .012f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.sparkle(at: Offset, r: Float, color: Color) = drawPath(Path().apply {
    moveTo(at.x, at.y - r)
    for ((x, y) in listOf(1f to 0f, 0f to 1f, -1f to 0f, 0f to -1f)) quadraticTo(at.x, at.y, at.x + x * r, at.y + y * r)
    close()
}, color)
