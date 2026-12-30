package com.ai.tinymodels.feature.server

import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.rememberDecorLoop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Everything that can be happening to the server, as Tiny acts it out. */
internal enum class ServerScene {
    EMPTY, LOOKING, READY, STARTING, CONNECTING, LIVE, SWITCHING, MODEL_FAILED, WIFI_LOST, FAILED, STOPPING, STOPPED, TIME_UP
}

internal fun serverScene(hero: ServerHeroPhase, model: ServerDetailModelPhase, wifiLost: Boolean, timeUp: Boolean): ServerScene = when (hero) {
    ServerHeroPhase.CATALOG -> ServerScene.LOOKING
    ServerHeroPhase.EMPTY -> ServerScene.EMPTY
    ServerHeroPhase.LOADING -> ServerScene.STARTING
    ServerHeroPhase.CONNECTING -> ServerScene.CONNECTING
    ServerHeroPhase.START_ERROR -> ServerScene.FAILED
    ServerHeroPhase.STOPPING -> ServerScene.STOPPING
    ServerHeroPhase.READY, ServerHeroPhase.STOPPED ->
        if (timeUp) ServerScene.TIME_UP else if (hero == ServerHeroPhase.STOPPED) ServerScene.STOPPED else ServerScene.READY
    ServerHeroPhase.LIVE -> when {
        // Nobody can reach the server, so this matters more than its model.
        wifiLost -> ServerScene.WIFI_LOST
        model == ServerDetailModelPhase.SWITCHING -> ServerScene.SWITCHING
        model == ServerDetailModelPhase.LOAD_FAILED -> ServerScene.MODEL_FAILED
        else -> ServerScene.LIVE
    }
}

/** [active] is the request being answered right now. */
internal fun ServerScene.mood(active: ServerTurnSource?): TinyMood = when (this) {
    ServerScene.EMPTY -> TinyMood.WAVING
    ServerScene.LOOKING -> TinyMood.CURIOUS
    ServerScene.READY -> TinyMood.HAPPY
    ServerScene.STARTING -> TinyMood.READING
    ServerScene.CONNECTING -> TinyMood.LISTENING
    ServerScene.SWITCHING -> TinyMood.THINKING
    ServerScene.MODEL_FAILED -> TinyMood.CONFUSED
    ServerScene.WIFI_LOST, ServerScene.FAILED -> TinyMood.WORRIED
    ServerScene.STOPPING -> TinyMood.WAVING
    ServerScene.STOPPED, ServerScene.TIME_UP -> TinyMood.SLEEPY
    ServerScene.LIVE -> when (active) {
        null -> TinyMood.IDLE
        ServerTurnSource.API, ServerTurnSource.SWITCH -> TinyMood.THINKING
        ServerTurnSource.CHAT -> TinyMood.TALKING
        ServerTurnSource.VOICE -> TinyMood.LISTENING
        ServerTurnSource.GAME -> TinyMood.CURIOUS
        ServerTurnSource.IMAGE -> TinyMood.PAINTING
    }
}

private const val WIDTH = 1.3f
private const val TINY = .8f

/** Tiny beside the server. A decoration: the words next to it say the same. */
@Composable
internal fun ServerSceneArt(scene: ServerScene, active: ServerTurnSource?, height: Dp, modifier: Modifier = Modifier) {
    val colors = LocalServerDetailColors.current
    val scheme = MaterialTheme.colorScheme
    val ink = remember(scheme, colors) { SceneInk.of(scheme.primary, scheme.surface, scheme.onSurface, colors.liveIcon, colors.error, scheme.tertiary) }
    // Read while drawing only, so the screen is not built again with every frame.
    val turn = rememberDecorLoop(2_600, easing = LinearEasing)
    Box(modifier.size(height * WIDTH, height).clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxSize()) { scene(scene, active != null, ink, turn.value) }
        Tiny(scene.mood(active), Modifier.offset(y = height * (1 - TINY)).size(height * TINY), energy = { .6f })
    }
}

private class SceneInk(val front: Color, val top: Color, val side: Color, val off: Color, val on: Color, val bad: Color, val accent: Color, val note: Color) {
    companion object {
        /** The rack takes its grey from the theme, so it belongs to every palette, light or dark. */
        fun of(primary: Color, surface: Color, ink: Color, on: Color, bad: Color, note: Color): SceneInk {
            val dark = surface.luminance() < .5f
            val base = lerp(lerp(surface, ink, if (dark) .42f else .48f), primary, .3f)
            return SceneInk(base, lerp(base, if (dark) ink else surface, .32f), lerp(base, if (dark) surface else ink, .28f), lerp(base, surface, if (dark) .5f else .6f), on, bad, primary, note)
        }
    }
}

private fun wave(turn: Float, times: Int = 1, shift: Float = 0f) = sin((turn * times + shift) * 2 * PI).toFloat()

private fun DrawScope.scene(scene: ServerScene, busy: Boolean, ink: SceneInk, turn: Float) {
    val h = size.height
    if (scene == ServerScene.LOOKING) return modelCard(Offset(h * 1.0f, h * (.56f + .015f * wave(turn))), h * .42f, ink, tilt = 7f + 2f * wave(turn))
    if (scene == ServerScene.SWITCHING) return swap(Offset(h * .99f, h * .55f), h, ink, turn)
    val blink = .55f + .45f * wave(turn, 3)
    rack(Offset(h * .68f, h * .945f), h * .5f, ink) { unit ->
        when (scene) {
            ServerScene.LIVE -> if (busy) lerp(ink.off, ink.on, (.5f + .5f * wave(turn, 4, unit * .33f))) else ink.on
            ServerScene.READY, ServerScene.STOPPING -> lerp(ink.off, ink.on, .75f)
            ServerScene.STARTING -> if (turn * 3 >= unit) lerp(ink.off, ink.on, .8f) else ink.off
            ServerScene.CONNECTING -> lerp(ink.off, ink.on, (.5f + .5f * wave(turn, 2, -unit * .2f)))
            ServerScene.MODEL_FAILED, ServerScene.FAILED -> if (unit == 1) lerp(ink.off, ink.bad, blink) else ink.off
            else -> ink.off
        }
    }
    when (scene) {
        ServerScene.STARTING -> cable(h, ink, plugged = true, flow = turn)
        ServerScene.STOPPING -> cable(h, ink, plugged = false, flow = turn)
        ServerScene.CONNECTING -> wifi(Offset(h * .93f, h * .22f), h * .17f, ink.on, turn, broken = false)
        ServerScene.WIFI_LOST -> wifi(Offset(h * .93f, h * .22f), h * .17f, ink.bad, turn, broken = true)
        ServerScene.LIVE -> orbit(Offset(h * .95f, h * .6f), h, ink, turn, fast = busy)
        ServerScene.FAILED -> warning(Offset(h * .95f, h * .15f), h * (.13f + .006f * wave(turn, 2)), ink)
        ServerScene.MODEL_FAILED -> warning(Offset(h * .95f, h * .15f), h * .12f, ink)
        ServerScene.TIME_UP -> clock(Offset(h * .95f, h * .17f), h * .12f, ink, turn)
        else -> Unit
    }
}

/** Three boxes on top of each other. [at] is the lower left corner; two lights in each. */
private fun DrawScope.rack(at: Offset, width: Float, ink: SceneInk, light: (Int) -> Color) {
    val unit = width * .37f
    val gap = width * .035f
    val depth = width * .13f
    drawOval(ink.side.copy(alpha = .22f), Offset(at.x - width * .06f, at.y - width * .05f), Size(width * 1.24f, width * .13f))
    repeat(3) { index ->
        val top = at.y - (index + 1) * unit - index * gap
        val left = at.x
        drawPath(Path().apply {
            moveTo(left + width, top); lineTo(left + width + depth, top - depth * .7f)
            lineTo(left + width + depth, top - depth * .7f + unit * .94f); lineTo(left + width, top + unit); close()
        }, ink.side)
        drawPath(Path().apply {
            moveTo(left + width * .02f, top + 1); lineTo(left + depth, top - depth * .7f)
            lineTo(left + width + depth, top - depth * .7f); lineTo(left + width, top + 1); close()
        }, ink.top)
        drawRoundRect(ink.front, Offset(left, top), Size(width, unit), CornerRadius(width * .05f))
        drawLine(ink.side, Offset(left + width * .12f, top + unit * .5f), Offset(left + width * .4f, top + unit * .5f), width * .035f, StrokeCap.Round)
        repeat(2) { lamp ->
            val spot = Offset(left + width * (.68f + .15f * lamp), top + unit * .5f)
            val color = light(index)
            drawCircle(color.copy(alpha = .28f), width * .075f, spot)
            drawCircle(color, width * .047f, spot)
        }
    }
}

/** From Tiny's hand to the server. Power runs through it, or the plug has just been pulled. */
private fun DrawScope.cable(h: Float, ink: SceneInk, plugged: Boolean, flow: Float) {
    val hand = Offset(h * .55f, h * .82f)
    val end = if (plugged) Offset(h * .72f, h * .72f) else Offset(h * (.64f - .015f * wave(flow, 2)), h * .74f)
    val path = Path().apply { moveTo(hand.x, hand.y); cubicTo(hand.x + h * .02f, h * .97f, end.x - h * .1f, h * .96f, end.x, end.y) }
    drawPath(path, ink.accent, style = Stroke(h * .024f, cap = StrokeCap.Round))
    if (plugged) drawPath(path, ink.on, style = Stroke(h * .014f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(h * .015f, h * .06f), -flow * h * .3f)))
    drawRoundRect(ink.accent, end - Offset(h * .035f, h * .03f), Size(h * .06f, h * .06f), CornerRadius(h * .015f))
    if (!plugged) {
        for (y in listOf(-.014f, .014f)) drawLine(ink.accent, end + Offset(h * .025f, h * y), end + Offset(h * .05f, h * y), h * .012f, StrokeCap.Round)
        val spark = .5f + .5f * wave(flow, 3)
        for (angle in listOf(-60f, -90f, -120f)) rotate(angle + 90f, end + Offset(h * .03f, 0f)) {
            drawLine(ink.note.copy(alpha = spark), end + Offset(h * .03f, -h * .06f), end + Offset(h * .03f, -h * .1f), h * .013f, StrokeCap.Round)
        }
    }
}

private fun DrawScope.wifi(at: Offset, r: Float, color: Color, turn: Float, broken: Boolean) {
    drawCircle(color, r * .13f, at)
    repeat(3) { ring ->
        val lit = if (broken) .35f else if ((turn * 4).toInt() > ring) 1f else .25f
        val size = r * (.42f + .3f * ring)
        drawArc(color.copy(alpha = lit), -135f, 90f, false, at - Offset(size, size), Size(2 * size, 2 * size), style = Stroke(r * .15f, cap = StrokeCap.Round))
    }
    if (broken) drawLine(color, at + Offset(-r * .7f, -r * .95f), at + Offset(r * .55f, r * .2f), r * .15f, StrokeCap.Round)
}

/** A ring of light around the server while it is open to others. */
private fun DrawScope.orbit(at: Offset, h: Float, ink: SceneInk, turn: Float, fast: Boolean) {
    val rx = h * .33f; val ry = h * .1f
    rotate(-14f, at) {
        // Only the front half, so the ring seems to pass behind the server.
        drawArc(ink.on.copy(alpha = .8f), 0f, 180f, false, at - Offset(rx, ry), Size(2 * rx, 2 * ry), style = Stroke(h * .012f, cap = StrokeCap.Round))
        val angle = turn * (if (fast) 2 else 1) * 2 * PI
        val dot = at + Offset(cos(angle).toFloat() * rx, sin(angle).toFloat() * ry)
        if (sin(angle) > -.15) drawCircle(ink.on, h * .032f, dot)
    }
}

private fun DrawScope.warning(at: Offset, r: Float, ink: SceneInk) {
    drawPath(Path().apply { moveTo(at.x, at.y - r); lineTo(at.x + r * 1.05f, at.y + r * .8f); lineTo(at.x - r * 1.05f, at.y + r * .8f); close() }, ink.bad,
        style = Stroke(r * .24f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawLine(ink.bad, at - Offset(0f, r * .32f), at + Offset(0f, r * .2f), r * .2f, StrokeCap.Round)
    drawCircle(ink.bad, r * .11f, at + Offset(0f, r * .53f))
}

private fun DrawScope.clock(at: Offset, r: Float, ink: SceneInk, turn: Float) {
    drawCircle(ink.accent, r, at, style = Stroke(r * .2f))
    drawLine(ink.accent, at, at - Offset(0f, r * .55f), r * .16f, StrokeCap.Round)
    rotate(360f * turn, at) { drawLine(ink.accent, at, at + Offset(r * .42f, 0f), r * .16f, StrokeCap.Round) }
}

private fun DrawScope.cube(at: Offset, r: Float, color: Color) {
    val x = r * .87f
    val line = Stroke(r * .16f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(Path().apply {
        moveTo(at.x, at.y - r); lineTo(at.x + x, at.y - r / 2); lineTo(at.x + x, at.y + r / 2); lineTo(at.x, at.y + r)
        lineTo(at.x - x, at.y + r / 2); lineTo(at.x - x, at.y - r / 2); close()
        moveTo(at.x - x, at.y - r / 2); lineTo(at.x, at.y); lineTo(at.x + x, at.y - r / 2); moveTo(at.x, at.y); lineTo(at.x, at.y + r)
    }, color, style = line)
}

private fun DrawScope.modelCard(at: Offset, side: Float, ink: SceneInk, tilt: Float) = rotate(tilt, at) {
    val corner = CornerRadius(side * .16f)
    drawRoundRect(ink.top, at - Offset(side / 2, side / 2), Size(side, side), corner)
    drawRoundRect(ink.accent, at - Offset(side / 2, side / 2), Size(side, side), corner, style = Stroke(side * .05f))
    cube(at, side * .24f, ink.accent)
}

/** One model goes, the other comes. */
private fun DrawScope.swap(at: Offset, h: Float, ink: SceneInk, turn: Float) {
    val r = h * .19f
    for (start in listOf(200f, 20f)) drawArc(ink.on, start + 360 * turn, 100f, false, at - Offset(r * 1.45f, r * 1.45f), Size(r * 2.9f, r * 2.9f), style = Stroke(h * .014f, cap = StrokeCap.Round))
    repeat(2) { index ->
        val angle = (turn + index * .5f) * 2 * PI
        modelCard(at + Offset(cos(angle).toFloat() * r * .85f, sin(angle).toFloat() * r * .85f), h * .23f, ink, tilt = if (index == 0) -8f else 8f)
    }
}

/** For the preview and the tests. */
internal val SCENE_HEIGHT = 148.dp
