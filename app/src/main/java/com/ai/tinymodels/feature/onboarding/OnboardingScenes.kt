package com.ai.tinymodels.feature.onboarding

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.core.ui.rememberDecorLoop
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyStance
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.feature.games.ChessColors
import com.ai.tinymodels.feature.games.ChessPieceIcon
import com.ai.tinymodels.feature.tiny.tinyMood
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * The picture of one page: Tiny among small copies of the real features. Every part drifts a little and moves
 * at its own speed while the page is swiped; [swipe] is 0 in the middle and 1 or -1 one page away.
 * It only decorates, so it has no description.
 */
@Composable
internal fun OnboardingScene(art: OnboardingArt, swipe: () -> Float, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        if (side.value <= 0f) return@BoxWithConstraints
        val colors = MaterialTheme.colorScheme
        val drift by rememberDecorLoop(2_600, reverse = true, easing = FastOutSlowInEasing)
        val moving = kotlin.math.abs(swipe()) < .99f
        val glow = when (art) {
            OnboardingArt.PRIVACY, OnboardingArt.START -> colors.primary
            OnboardingArt.ASK, OnboardingArt.CREATE -> colors.secondary
            OnboardingArt.PLAY -> colors.tertiary
        }
        Box(Modifier.size(side)) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = .30f), Color.Transparent), center, size.minDimension * .54f), size.minDimension * .54f)
            }
            val scene = Scene(side, { drift }, swipe, moving)
            when (art) {
                OnboardingArt.PRIVACY -> scene.PrivateScene(this)
                OnboardingArt.ASK -> scene.AskScene(this)
                OnboardingArt.CREATE -> scene.CreateScene(this)
                OnboardingArt.PLAY -> scene.PlayScene(this)
                OnboardingArt.START -> scene.StartScene(this)
            }
        }
    }
}

/** Places parts by fractions of the picture, so it looks the same on every screen. */
private class Scene(val side: Dp, val drift: () -> Float, val swipe: () -> Float, val moving: Boolean) {
    /** [depth] above 0 is near and moves far. [sway] is how much it floats up and down. */
    fun at(x: Float, y: Float, width: Float, height: Float = width, depth: Float = 0f, sway: Float = 0f, turn: Float = 0f): Modifier =
        Modifier.offset(side * x, side * y).size(side * width, side * height).graphicsLayer {
            translationX = -swipe() * depth * side.toPx()
            translationY = (drift() - .5f) * sway * side.toPx()
            rotationZ = turn
        }

    @Composable
    fun Tiny(art: OnboardingArt, modifier: Modifier, stance: TinyStance = TinyStance.STAND, voice: () -> Float = { 0f }) =
        Tiny(art.tinyMood, modifier, energy = voice, stance = stance, moving = moving)

    @Composable
    fun Chip(icon: ImageVector, fill: Color, ink: Color, modifier: Modifier) = Surface(modifier, shape = CircleShape, color = fill, contentColor = ink, shadowElevation = 6.dp) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.fillMaxSize(.52f)) }
    }

    /** Lines that stand for text in any language. */
    @Composable
    fun Lines(color: Color, vararg widths: Float) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(side * .022f)) {
            for (width in widths) Box(Modifier.fillMaxWidth(width).height(side * .024f).background(color, CircleShape))
        }
    }

    @Composable
    fun PrivateScene(scope: BoxScope) = with(scope) {
        val colors = MaterialTheme.colorScheme
        val phone = RoundedCornerShape(side * .075f)
        Box(at(.26f, .03f, .48f, .90f, depth = .10f).clip(phone).background(Brush.verticalGradient(listOf(colors.primaryContainer, colors.surfaceContainerHigh)))
            .border(side * .014f, colors.outline, phone)) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = side * .03f).size(side * .11f, side * .018f).background(colors.outline, CircleShape))
            Column(Modifier.padding(horizontal = side * .055f).padding(top = side * .10f)) { Lines(colors.onPrimaryContainer.copy(alpha = .28f), 1f, .8f, .55f) }
        }
        Tiny(OnboardingArt.PRIVACY, at(.17f, .30f, .66f, depth = .24f))
        Chip(Icons.Rounded.Lock, colors.primary, colors.onPrimary, at(.74f, .14f, .19f, depth = .46f, sway = .04f))
        Chip(Icons.Rounded.WifiOff, colors.surfaceContainerHighest, colors.onSurface, at(.06f, .22f, .16f, depth = .38f, sway = -.05f))
    }

    @Composable
    fun AskScene(scope: BoxScope) = with(scope) {
        val colors = MaterialTheme.colorScheme
        Surface(at(.02f, .10f, .31f, .38f, depth = .14f, sway = .02f, turn = -9f), shape = RoundedCornerShape(side * .04f), color = colors.surfaceContainerHighest, shadowElevation = 6.dp) {
            Column(Modifier.padding(side * .035f), verticalArrangement = Arrangement.spacedBy(side * .028f)) {
                Box(Modifier.size(side * .10f, side * .05f).background(colors.tertiary, RoundedCornerShape(side * .015f)))
                Lines(colors.onSurface.copy(alpha = .30f), 1f, .9f, 1f, .7f)
                Box(Modifier.fillMaxWidth(.85f).height(side * .026f).background(colors.secondary, CircleShape))
            }
        }
        Surface(at(.46f, .05f, .52f, .19f, depth = .40f, sway = -.03f), shape = RoundedCornerShape(side * .06f, side * .06f, side * .015f, side * .06f), color = colors.primary, shadowElevation = 6.dp) {
            Column(Modifier.padding(side * .045f)) { Lines(colors.onPrimary.copy(alpha = .75f), .95f, .6f) }
        }
        Tiny(OnboardingArt.ASK, at(.20f, .31f, .64f, depth = .24f), voice = { .5f + .5f * sin(System.currentTimeMillis() % 100_000 / 150f) })
        Surface(at(.61f, .75f, .37f, .15f, depth = .48f, sway = .03f), shape = CircleShape, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer, shadowElevation = 6.dp) {
            Box {
                Icon(Icons.Rounded.Mic, null, Modifier.align(Alignment.CenterStart).padding(start = side * .03f).size(side * .08f))
                val wave by rememberDecorLoop(1_100)
                Canvas(Modifier.fillMaxSize().padding(start = side * .12f, end = side * .04f, top = side * .03f, bottom = side * .03f)) {
                    repeat(7) { index ->
                        val tall = size.height * (.35f + .6f * ((1 + sin(wave * 2 * PI - index * .9)) / 2).toFloat())
                        val x = size.width * (index + .5f) / 7
                        drawRoundRect(colors.secondary, Offset(x - size.width * .035f, (size.height - tall) / 2), Size(size.width * .07f, tall), CornerRadius(size.width * .035f))
                    }
                }
            }
        }
    }

    @Composable
    fun CreateScene(scope: BoxScope) = with(scope) {
        val colors = MaterialTheme.colorScheme
        val painted by rememberDecorLoop(5_200, reverse = true, easing = FastOutSlowInEasing)
        Surface(at(.30f, .06f, .66f, .62f, depth = .12f, turn = 4f), shape = RoundedCornerShape(side * .05f), color = colors.surface, shadowElevation = 10.dp) {
            Canvas(Modifier.fillMaxSize().padding(side * .035f).clip(RoundedCornerShape(side * .03f)).background(colors.surfaceContainerHighest)) {
                // First a sketch, then the colours follow the brush.
                landscape(sketch = true, ink = colors.outline)
                clipRect(right = size.width * (.12f + .88f * painted)) { landscape(sketch = false, ink = colors.outline) }
            }
        }
        Tiny(OnboardingArt.CREATE, at(-.02f, .33f, .64f, depth = .30f))
        listOf(colors.primary, colors.secondary, colors.tertiary, Color(0xFFFFC857)).forEachIndexed { index, color ->
            Box(at(.60f + .095f * index, .80f, .075f, depth = .44f, sway = if (index % 2 == 0) .03f else -.03f).background(color, CircleShape).border(side * .008f, colors.surface, CircleShape))
        }
    }

    private fun DrawScope.landscape(sketch: Boolean, ink: Color) {
        val w = size.width
        val h = size.height
        val back = Path().apply { moveTo(0f, h * .62f); cubicTo(w * .25f, h * .32f, w * .42f, h * .72f, w * .62f, h * .46f); quadraticTo(w * .82f, h * .26f, w, h * .52f); lineTo(w, h); lineTo(0f, h); close() }
        val front = Path().apply { moveTo(0f, h * .82f); cubicTo(w * .3f, h * .62f, w * .6f, h * .98f, w, h * .72f); lineTo(w, h); lineTo(0f, h); close() }
        val sun = Offset(w * .74f, h * .24f)
        if (sketch) {
            val line = Stroke(w * .010f)
            drawPath(back, ink, .6f, line); drawPath(front, ink, .6f, line); drawCircle(ink, h * .11f, sun, .6f, line)
            return
        }
        drawRect(Brush.verticalGradient(listOf(Color(0xFF8EC9FF), Color(0xFFFFE2C2))))
        drawCircle(Color.White.copy(alpha = .4f), h * .17f, sun)
        drawCircle(Color(0xFFFFD166), h * .11f, sun)
        drawPath(back, Color(0xFF8E7CC3))
        drawPath(front, Color(0xFF5DBB83))
        for ((x, y) in listOf(.18f to .80f, .30f to .84f)) {
            drawLine(Color(0xFF7A5236), Offset(w * x, h * y), Offset(w * x, h * (y - .10f)), w * .016f)
            drawCircle(Color(0xFF2F8F5B), h * .075f, Offset(w * x, h * (y - .15f)))
        }
    }

    @Composable
    fun PlayScene(scope: BoxScope) = with(scope) {
        val colors = MaterialTheme.colorScheme
        val squares = remember(colors) { ChessColors.of(colors) }
        val hop by rememberDecorLoop(1_900, reverse = true, easing = FastOutSlowInEasing)
        Canvas(at(.17f, .30f, .66f, depth = .20f).clip(RoundedCornerShape(side * .05f))) {
            val cell = size.width / 4
            for (row in 0..3) for (column in 0..3) drawRect(if ((row + column) % 2 == 0) squares.light else squares.dark, Offset(column * cell, row * cell), Size(cell, cell))
        }
        // Tiny holds on to the board, so both move together.
        Tiny(OnboardingArt.PLAY, at(.29f, .30f - .44f * com.ai.tinymodels.core.ui.tiny.TINY_PEEK_EDGE, .44f, depth = .20f), TinyStance.PEEK)
        val cell = .165f
        for ((kind, white, place) in listOf(
            Triple(PieceKind.KING, false, 3 to 0), Triple(PieceKind.PAWN, false, 1 to 1), Triple(PieceKind.QUEEN, true, 0 to 2), Triple(PieceKind.PAWN, true, 2 to 3)
        )) ChessPieceIcon(kind, white, at(.17f + cell * place.first, .30f + cell * place.second, cell, depth = .20f))
        ChessPieceIcon(PieceKind.KNIGHT, true, at(.17f + cell, .30f + cell * 2, cell * 1.25f, depth = .26f).graphicsLayer {
            translationX = hop * cell * side.toPx()
            translationY = (-hop * 2 * cell + -.07f * sin(hop * PI).toFloat()) * side.toPx() + hop * cell * side.toPx()
        })
        Surface(at(.70f, .70f, .28f, .27f, depth = .46f, sway = .03f, turn = 8f), shape = RoundedCornerShape(side * .035f), color = colors.surfaceContainerHighest, shadowElevation = 8.dp) {
            Column(Modifier.padding(side * .03f), verticalArrangement = Arrangement.spacedBy(side * .022f)) {
                Box(Modifier.fillMaxWidth().height(side * .06f).background(Brush.horizontalGradient(listOf(colors.primary, colors.tertiary)), RoundedCornerShape(side * .015f)))
                Lines(colors.onSurface.copy(alpha = .30f), 1f, .8f, .9f)
            }
        }
        Chip(Icons.Rounded.LocalFireDepartment, colors.tertiaryContainer, colors.onTertiaryContainer, at(.04f, .20f, .18f, depth = .42f, sway = -.04f))
    }

    @Composable
    fun StartScene(scope: BoxScope) = with(scope) {
        val colors = MaterialTheme.colorScheme
        Tiny(OnboardingArt.START, at(.16f, .20f, .68f, depth = .22f))
        // The first letters of some of the app's languages.
        val letters = listOf(Triple("அ", .02f, .30f), Triple("あ", .80f, .22f), Triple("Я", .06f, .66f), Triple("हि", .78f, .56f), Triple("A", .23f, .05f))
        letters.forEachIndexed { index, (letter, x, y) ->
            Surface(at(x, y, .17f, depth = .30f + .05f * (index % 3), sway = if (index % 2 == 0) .035f else -.035f), shape = RoundedCornerShape(side * .05f),
                color = listOf(colors.primaryContainer, colors.secondaryContainer, colors.tertiaryContainer)[index % 3],
                contentColor = listOf(colors.onPrimaryContainer, colors.onSecondaryContainer, colors.onTertiaryContainer)[index % 3], shadowElevation = 5.dp) {
                Box(contentAlignment = Alignment.Center) {
                    // A picture, so it does not grow with the text size.
                    Text(letter, fontSize = with(LocalDensity.current) { (side * .075f).toSp() }, fontWeight = FontWeight.Bold)
                }
            }
        }
        Chip(Icons.Rounded.Check, colors.primary, colors.onPrimary, at(.60f, .04f, .14f, depth = .44f, sway = .04f))
        listOf(Color(0xFFBD93F9), Color(0xFF0969DA), Color(0xFF88C0D0), Color(0xFFFF79C6), Color(0xFF82AAFF)).forEachIndexed { index, color ->
            Box(at(.23f + .115f * index, .905f, .08f, depth = .36f).background(color, CircleShape).border(side * .008f, colors.surface, CircleShape))
        }
    }
}
