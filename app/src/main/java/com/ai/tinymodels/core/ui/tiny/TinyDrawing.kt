package com.ai.tinymodels.core.ui.tiny

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import com.ai.tinymodels.domain.model.TinyLook
import com.ai.tinymodels.domain.model.TinyOutfit
import com.ai.tinymodels.domain.model.TinyShell
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** All colours of one Tiny. The face screen is always dark, so the eyes read the same in every theme. */
internal class TinyColors(
    val top: Color, val bottom: Color, val accent: Color, val screen: Color, val eye: Color, val shadow: Color, val spark: Color
) {
    val line: Color = lerp(bottom, Color.Black, .22f)

    companion object {
        fun of(scheme: ColorScheme, shell: TinyShell): TinyColors {
            val own = shell == TinyShell.THEME
            val top = if (own) lerp(scheme.primary, Color.White, .34f) else Color(shell.top)
            val bottom = if (own) lerp(scheme.primary, Color(0xFF2A1F5C), .22f) else Color(shell.bottom)
            val accent = if (own) scheme.tertiary else Color(shell.accent)
            return TinyColors(
                top, bottom, accent, screen = lerp(bottom, Color(0xFF0B0E1A), .84f), eye = lerp(top, Color.White, .8f),
                shadow = Color.Black, spark = scheme.tertiary
            )
        }
    }
}

private val CHEEK = Color(0xFFFF8FA3)
private val MOUTH = Color(0xFF6E1F3A)
private val TONGUE = Color(0xFFFF7F96)
private val HEART = Color(0xFFFF5C7A)
private val CONFETTI = listOf(Color(0xFFFFC857), Color(0xFF57C4E5), Color(0xFFFF7B9C), Color(0xFF7BE0AD), Color(0xFFB79CFF))

/** Draws Tiny standing in the middle. [effect] fades with the mood that brings it. */
internal fun DrawScope.drawTiny(
    pose: TinyPose, look: TinyLook, colors: TinyColors, t: Long, effect: TinyEffect, effectAlpha: Float, headOnly: Boolean,
    shadow: Boolean = true
) {
    val side = size.minDimension
    // Small sizes show the face only, larger and lower, so it stays readable.
    val zoom = if (headOnly) 1.42f else 1f
    val s = side * zoom
    translate((size.width - s) / 2, (size.height - s) / 2 + if (headOnly) s * .1f else 0f) {
        val cx = s / 2
        val floor = s * .945f
        if (!headOnly && shadow) {
            val rise = (pose.lift / .13f).coerceIn(0f, 1f)
            val width = s * .40f * (1 - .35f * rise) * pose.squash
            drawOval(colors.shadow.copy(alpha = .2f * (1 - .5f * rise)), Offset(cx - width / 2, floor - s * .018f), Size(width, s * .042f))
        }
        if (effect == TinyEffect.WEIGHTS || effect == TinyEffect.SOUND) effect(effect, effectAlpha, t, cx, s, colors)
        translate(0f, -pose.lift * s) {
            rotate(pose.lean, Offset(cx, floor)) {
                scale(pose.squash, 2 - pose.squash, Offset(cx, floor)) {
                    if (!headOnly) body(pose, look, colors, cx, s)
                    head(pose, look, colors, cx, s)
                    if (!headOnly) arms(pose, look, colors, cx, s)
                }
            }
        }
        if (effect != TinyEffect.WEIGHTS && effect != TinyEffect.SOUND) effect(effect, effectAlpha, t, cx, s, colors)
    }
}

/** Tiny behind an edge: the face above it and both hands on it. */
internal fun DrawScope.drawTinyPeek(pose: TinyPose, look: TinyLook, colors: TinyColors) {
    val s = size.width
    val cx = s / 2
    val edge = s * TINY_PEEK_EDGE
    clipRect(-s, -s, 2 * s, edge) {
        translate(0f, (.03f - pose.lift * .5f) * s) {
            rotate(pose.lean * .8f, Offset(cx, edge)) { head(pose, look, colors, cx, s) }
        }
    }
    for (side in listOf(-1f, 1f)) {
        val x = cx + side * s * .34f
        drawRoundRect(colors.line.copy(alpha = .6f), Offset(x - s * .062f, edge - s * .052f), Size(s * .124f, s * .1f), CornerRadius(s * .05f))
        drawRoundRect(lerp(colors.top, Color.White, .2f), Offset(x - s * .056f, edge - s * .046f), Size(s * .112f, s * .088f), CornerRadius(s * .044f))
        for (finger in listOf(-.018f, .018f)) {
            drawLine(colors.line.copy(alpha = .35f), Offset(x + finger * s, edge + s * .008f), Offset(x + finger * s, edge + s * .034f), s * .008f, StrokeCap.Round)
        }
    }
}

/** The last of an effect while Tiny already does something else. */
internal fun DrawScope.drawTinyEffectOnly(effect: TinyEffect, alpha: Float, t: Long, colors: TinyColors) {
    val s = size.minDimension
    translate((size.width - s) / 2, (size.height - s) / 2) { effect(effect, alpha, t, s / 2, s, colors) }
}

private fun DrawScope.body(pose: TinyPose, look: TinyLook, c: TinyColors, cx: Float, s: Float) {
    for (x in listOf(cx - s * .085f, cx + s * .085f)) {
        drawRoundRect(c.line, Offset(x - s * .055f, s * .885f), Size(s * .11f, s * .06f), CornerRadius(s * .03f))
    }
    val left = cx - s * .165f
    drawRoundRect(
        Brush.verticalGradient(listOf(lerp(c.top, c.bottom, .35f), c.bottom), s * .66f, s * .92f),
        Offset(left, s * .655f), Size(s * .33f, s * .265f), CornerRadius(s * .13f)
    )
    // The light on the chest is Tiny's heart: it brightens with the mood.
    val heart = Offset(cx, s * .80f)
    drawCircle(c.accent.copy(alpha = .28f * pose.glow), s * .065f, heart)
    drawCircle(lerp(lerp(c.bottom, Color.Black, .25f), c.accent, .35f + .65f * pose.glow), s * .034f, heart)
    if (look.outfit == TinyOutfit.SCARF) {
        val scarf = Color(0xFFE4572E)
        drawRoundRect(scarf, Offset(cx - s * .17f, s * .665f), Size(s * .34f, s * .065f), CornerRadius(s * .033f))
        rotate(8f, Offset(cx + s * .08f, s * .70f)) {
            drawRoundRect(lerp(scarf, Color.Black, .1f), Offset(cx + s * .055f, s * .70f), Size(s * .06f, s * .13f), CornerRadius(s * .02f))
            drawRect(lerp(scarf, Color.White, .55f), Offset(cx + s * .055f, s * .79f), Size(s * .06f, s * .014f))
        }
    }
    if (look.outfit == TinyOutfit.BOW) bow(Offset(cx, s * .705f), s * .075f, Color(0xFFE63E6D))
}

private fun DrawScope.arms(pose: TinyPose, look: TinyLook, c: TinyColors, cx: Float, s: Float) {
    for ((direction, angle) in listOf(-1f to pose.armLeft, 1f to pose.armRight)) {
        val shoulder = Offset(cx + direction * s * .155f, s * .725f)
        val turn = angle * PI.toFloat() / 180
        val hand = Offset(shoulder.x + direction * sin(turn) * s * .155f, shoulder.y + cos(turn) * s * .135f)
        drawLine(c.line, shoulder, hand, s * .062f, StrokeCap.Round)
        drawLine(lerp(c.bottom, c.top, .15f), shoulder, hand, s * .05f, StrokeCap.Round)
        drawCircle(c.line.copy(alpha = .5f), s * .038f, hand)
        drawCircle(lerp(c.top, Color.White, .2f), s * .034f, hand)
        if (direction > 0 && (look.outfit == TinyOutfit.ARTIST || pose.brush > .5f)) brush(hand, s, angle)
    }
}

private fun DrawScope.brush(hand: Offset, s: Float, angle: Float) = rotate(150f - angle, hand) {
    drawLine(Color(0xFFB77B4B), hand + Offset(0f, s * .03f), hand - Offset(0f, s * .10f), s * .016f, StrokeCap.Round)
    drawLine(Color(0xFFB9C2D0), hand - Offset(0f, s * .10f), hand - Offset(0f, s * .115f), s * .022f)
    drawLine(Color(0xFF57C4E5), hand - Offset(0f, s * .12f), hand - Offset(0f, s * .15f), s * .024f, StrokeCap.Round)
}

private fun DrawScope.head(pose: TinyPose, look: TinyLook, c: TinyColors, cx: Float, s: Float) {
    val w = s * .60f; val h = s * .455f; val top = s * .225f; val left = cx - w / 2; val middle = top + h / 2
    val hidesAntenna = look.outfit in setOf(TinyOutfit.BEANIE, TinyOutfit.SANTA, TinyOutfit.PARTY, TinyOutfit.CROWN, TinyOutfit.ARTIST)
    if (!hidesAntenna) antenna(pose, look, c, cx, top, s)
    // Ears.
    for (x in listOf(left - s * .022f, left + w - s * .038f)) {
        drawRoundRect(c.accent, Offset(x, middle - s * .075f), Size(s * .06f, s * .15f), CornerRadius(s * .03f))
        drawRoundRect(lerp(c.accent, Color.Black, .18f), Offset(x, middle + s * .01f), Size(s * .06f, s * .065f), CornerRadius(s * .03f))
    }
    drawRoundRect(Brush.verticalGradient(listOf(c.top, c.bottom), top, top + h), Offset(left, top), Size(w, h), CornerRadius(s * .185f))
    // Light from the upper left makes the head round.
    drawRoundRect(
        Brush.radialGradient(listOf(Color.White.copy(alpha = .5f), Color.Transparent), Offset(left + w * .3f, top + h * .05f), w * .5f),
        Offset(left, top), Size(w, h), CornerRadius(s * .185f)
    )
    val screen = Rect(left + s * .058f, top + s * .07f, left + w - s * .058f, top + h - s * .052f)
    val round = CornerRadius(s * .125f)
    drawRoundRect(c.line.copy(alpha = .55f), Offset(screen.left - s * .008f, screen.top - s * .008f), Size(screen.width + s * .016f, screen.height + s * .016f), round)
    drawRoundRect(c.screen, screen.topLeft, screen.size, round)
    clipPath(Path().apply { addRoundRect(RoundRect(screen, round)) }) {
        face(pose, c, screen, s)
        // A soft reflection on the glass.
        rotate(-24f, screen.topLeft) {
            drawRect(Color.White.copy(alpha = .05f), Offset(screen.left - s * .1f, screen.top + s * .03f), Size(s * .22f, s * .6f))
        }
    }
    headwear(look, c, cx, top, w, middle, s)
}

private fun DrawScope.antenna(pose: TinyPose, look: TinyLook, c: TinyColors, cx: Float, top: Float, s: Float) {
    val foot = Offset(cx, top + s * .01f)
    rotate(pose.antenna, foot) {
        val tip = Offset(cx, top - s * .10f)
        drawLine(c.line, foot, tip, s * .022f, StrokeCap.Round)
        if (look.outfit == TinyOutfit.SPROUT) {
            val green = Color(0xFF6CCB5F)
            for (side in listOf(-1f, 1f)) {
                val leaf = Path().apply {
                    moveTo(tip.x, tip.y)
                    quadraticTo(tip.x + side * s * .03f, tip.y - s * .10f, tip.x + side * s * .115f, tip.y - s * .065f)
                    quadraticTo(tip.x + side * s * .09f, tip.y + s * .02f, tip.x, tip.y)
                }
                drawPath(leaf, if (side < 0) green else lerp(green, Color.White, .22f))
            }
        } else {
            drawCircle(c.accent.copy(alpha = .15f + .3f * pose.glow), s * (.05f + .025f * pose.glow), tip)
            drawCircle(lerp(c.accent, Color.White, .35f * pose.glow), s * .036f, tip)
            drawCircle(Color.White.copy(alpha = .6f), s * .011f, tip - Offset(s * .01f, s * .012f))
        }
    }
}

private fun DrawScope.face(pose: TinyPose, c: TinyColors, screen: Rect, s: Float) {
    val cx = screen.center.x + pose.lookX * s * .034f
    val eyeY = screen.top + screen.height * .43f + pose.lookY * s * .03f
    val line = Stroke(s * .026f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    for ((direction, grow) in listOf(-1f to pose.eyeScaleLeft, 1f to pose.eyeScaleRight)) {
        val center = Offset(cx + direction * s * .108f, eyeY)
        val open = 1 - pose.eyeArc
        if (open > .02f) {
            val width = s * .082f * grow
            val height = (s * .118f * grow * pose.eyeOpen * open).coerceAtLeast(s * .02f)
            val ink = c.eye.copy(alpha = (open * 2).coerceAtMost(1f))
            drawCircle(Brush.radialGradient(listOf(c.eye.copy(alpha = .22f * open), Color.Transparent), center, s * .10f), s * .10f, center)
            if (pose.eyeOpen < .3f && pose.eyeArc < .3f) {
                // Closed lids curve down softly; a flat line looks switched off.
                drawArc(ink, 20f, 140f, false, Offset(center.x - s * .042f, center.y - s * .045f), Size(s * .084f, s * .066f), style = Stroke(s * .022f, cap = StrokeCap.Round))
            } else {
                drawRoundRect(ink, Offset(center.x - width / 2, center.y - height / 2), Size(width, height), CornerRadius(width / 2))
                val pupil = center + Offset(pose.lookX * width * .17f, pose.lookY * height * .16f + height * .04f)
                if (height > s * .075f) {
                    drawCircle(c.screen.copy(alpha = open), s * .0245f * grow, pupil)
                    drawCircle(Color.White.copy(alpha = open), s * .0085f, pupil + Offset(s * .008f, -s * .009f))
                }
            }
        }
        if (pose.eyeArc > .02f) {
            drawArc(
                c.eye.copy(alpha = pose.eyeArc), 200f, 140f, false, Offset(center.x - s * .05f, center.y - s * .035f), Size(s * .10f, s * .095f), style = line
            )
        }
        if (pose.brow > .02f) {
            val raise = pose.browLift * direction * s * .014f
            val y = eyeY - s * .092f * grow - raise
            drawLine(c.eye.copy(alpha = .9f * pose.brow), Offset(center.x - s * .032f, y + direction * raise * .5f), Offset(center.x + s * .032f, y - direction * raise * .5f), s * .018f, StrokeCap.Round)
        }
        if (pose.blush > .02f) {
            drawOval(CHEEK.copy(alpha = .6f * pose.blush), Offset(center.x + direction * s * .058f - s * .03f, eyeY + s * .062f), Size(s * .06f, s * .034f))
        }
    }
    val mouth = Offset(cx, screen.top + screen.height * .72f + pose.lookY * s * .02f)
    val half = s * .05f * pose.mouthWidth
    val curve = pose.mouthCurve * s * .042f
    if (pose.mouthOpen > .06f) {
        val round = pose.mouthRound
        val up = s * .052f * pose.mouthOpen * round
        val down = s * (.09f - .032f * round) * pose.mouthOpen + curve.coerceAtLeast(0f) * .45f * (1 - round)
        val sag = curve * .5f * (1 - round)
        val y = mouth.y - s * .004f
        val lips = Path().apply {
            moveTo(mouth.x - half, y)
            cubicTo(mouth.x - half * .9f, y - up * 1.33f + sag, mouth.x + half * .9f, y - up * 1.33f + sag, mouth.x + half, y)
            cubicTo(mouth.x + half * .98f, y + down * 1.33f, mouth.x - half * .98f, y + down * 1.33f, mouth.x - half, y)
            close()
        }
        drawPath(lips, MOUTH)
        clipPath(lips) {
            drawOval(TONGUE, Offset(mouth.x - half * .72f, y + down * .57f), Size(half * 1.44f, down * 1.1f))
            val teeth = (1 - round * 1.6f).coerceAtLeast(0f) * ((pose.mouthOpen - .22f) * 4).coerceIn(0f, 1f)
            if (teeth > 0f) drawRoundRect(
                Color.White.copy(alpha = teeth), Offset(mouth.x - half * .66f, y - s * .03f), Size(half * 1.32f, s * .043f + sag * .75f), CornerRadius(s * .008f)
            )
        }
        drawPath(lips, c.eye, style = Stroke(s * .017f, join = StrokeJoin.Round))
    } else {
        drawPath(Path().apply {
            moveTo(mouth.x - half, mouth.y - curve * .4f)
            quadraticTo(mouth.x, mouth.y + curve * 1.3f, mouth.x + half, mouth.y - curve * .4f)
        }, c.eye, style = Stroke(s * .021f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.headwear(look: TinyLook, c: TinyColors, cx: Float, top: Float, w: Float, middle: Float, s: Float) {
    val left = cx - w / 2
    when (look.outfit) {
        TinyOutfit.GLASSES -> {
            val frame = Color(0xFFFFD166)
            for (side in listOf(-1f, 1f)) drawCircle(frame, s * .088f, Offset(cx + side * s * .108f, top + s * .215f), style = Stroke(s * .017f))
            drawLine(frame, Offset(cx - s * .022f, top + s * .205f), Offset(cx + s * .022f, top + s * .205f), s * .017f)
        }
        TinyOutfit.HEADPHONES -> {
            val band = Color(0xFF2B3050); val pad = Color(0xFFFF7B9C)
            drawArc(band, 190f, 160f, false, Offset(left - s * .012f, top - s * .035f), Size(w + s * .024f, s * .5f), style = Stroke(s * .036f, cap = StrokeCap.Round))
            for (x in listOf(left - s * .05f, left + w - s * .042f)) {
                drawRoundRect(band, Offset(x, middle - s * .095f), Size(s * .092f, s * .19f), CornerRadius(s * .046f))
                drawRoundRect(pad, Offset(x + s * .02f, middle - s * .07f), Size(s * .052f, s * .14f), CornerRadius(s * .026f))
            }
        }
        TinyOutfit.BEANIE, TinyOutfit.SANTA -> {
            val santa = look.outfit == TinyOutfit.SANTA
            val wool = if (santa) Color(0xFFD9364F) else Color(0xFF3E7CB1)
            val brim = if (santa) Color(0xFFF1F3FA) else lerp(wool, Color.White, .35f)
            val hat = Path().apply {
                moveTo(left + w * .13f, top + s * .06f)
                if (santa) {
                    cubicTo(left + w * .2f, top - s * .16f, left + w * .66f, top - s * .24f, left + w * .97f, top - s * .03f)
                    quadraticTo(left + w * .82f, top - s * .06f, left + w * .87f, top + s * .06f)
                } else cubicTo(left + w * .16f, top - s * .17f, left + w * .84f, top - s * .17f, left + w * .87f, top + s * .06f)
                close()
            }
            drawPath(hat, wool)
            drawRoundRect(brim, Offset(left + w * .09f, top + s * .012f), Size(w * .82f, s * .075f), CornerRadius(s * .037f))
            if (santa) drawCircle(Color(0x33283050), s * .047f, Offset(left + w * .99f, top + s * .0f))
            drawCircle(brim, s * .042f, if (santa) Offset(left + w * .99f, top) else Offset(cx, top - s * .125f))
        }
        TinyOutfit.PARTY -> {
            val hat = Path().apply {
                moveTo(cx - s * .115f, top + s * .035f); lineTo(cx, top - s * .19f); lineTo(cx + s * .115f, top + s * .035f)
                quadraticTo(cx, top + s * .075f, cx - s * .115f, top + s * .035f); close()
            }
            drawPath(hat, Color(0xFF7B61FF))
            clipPath(hat) {
                listOf(-.02f to -.01f, .05f to -.05f, -.03f to -.09f, .02f to .035f, -.07f to .02f, .01f to -.14f).forEachIndexed { index, (x, y) ->
                    drawCircle(CONFETTI[index % CONFETTI.size], s * .017f, Offset(cx + x * s, top + y * s))
                }
            }
            drawCircle(Color(0xFFFFC857), s * .034f, Offset(cx, top - s * .19f))
        }
        TinyOutfit.CROWN -> {
            val gold = Color(0xFFFFC857)
            val y = top + s * .035f
            drawPath(Path().apply {
                moveTo(cx - s * .13f, y); lineTo(cx - s * .15f, y - s * .13f); lineTo(cx - s * .07f, y - s * .075f); lineTo(cx, y - s * .16f)
                lineTo(cx + s * .07f, y - s * .075f); lineTo(cx + s * .15f, y - s * .13f); lineTo(cx + s * .13f, y); close()
            }, gold)
            drawRect(lerp(gold, Color.Black, .14f), Offset(cx - s * .13f, y - s * .025f), Size(s * .26f, s * .025f))
            for ((x, color) in listOf(-.15f to HEART, 0f to Color(0xFF57C4E5), .15f to HEART)) drawCircle(color, s * .017f, Offset(cx + x * s, y - if (x == 0f) s * .16f else s * .13f))
        }
        TinyOutfit.ARTIST -> {
            val beret = Color(0xFFD9364F)
            rotate(-9f, Offset(cx, top)) {
                drawOval(beret, Offset(cx - s * .225f, top - s * .075f), Size(s * .42f, s * .15f))
                drawOval(Color.White.copy(alpha = .16f), Offset(cx - s * .17f, top - s * .062f), Size(s * .2f, s * .05f))
                drawLine(lerp(beret, Color.Black, .3f), Offset(cx - s * .02f, top - s * .07f), Offset(cx - s * .005f, top - s * .105f), s * .018f, StrokeCap.Round)
            }
        }
        TinyOutfit.NONE, TinyOutfit.SPROUT, TinyOutfit.SCARF, TinyOutfit.BOW -> Unit
    }
}

private fun DrawScope.bow(at: Offset, r: Float, color: Color) {
    for (side in listOf(-1f, 1f)) drawPath(Path().apply {
        moveTo(at.x, at.y); lineTo(at.x + side * r, at.y - r * .62f); quadraticTo(at.x + side * r * 1.2f, at.y, at.x + side * r, at.y + r * .62f); close()
    }, color)
    drawCircle(lerp(color, Color.Black, .2f), r * .28f, at)
}

private fun part(t: Long, period: Int, index: Int, count: Int): Float =
    Math.floorMod(t + period.toLong() * index / count, period.toLong()).toFloat() / period

private fun DrawScope.effect(kind: TinyEffect, alpha: Float, t: Long, cx: Float, s: Float, c: TinyColors) {
    if (alpha <= .02f) return
    val face = Offset(cx, s * .45f)
    when (kind) {
        TinyEffect.NONE -> Unit
        TinyEffect.SOUND -> repeat(3) { i ->
            val p = part(t, 2_100, i, 3)
            drawCircle(c.spark.copy(alpha = alpha * .45f * (1 - p)), s * (.34f + .2f * p), face, style = Stroke(s * .012f))
        }
        TinyEffect.DOTS -> repeat(3) { i ->
            val bounce = sin(part(t, 1_200, 2 - i, 6) * 2 * PI).toFloat().coerceAtLeast(0f)
            drawCircle(c.spark.copy(alpha = alpha * (.45f + .55f * bounce)), s * .02f, Offset(cx + s * (.27f + .07f * i), s * (.155f - .025f * i) - s * .03f * bounce))
        }
        TinyEffect.SPARKS -> repeat(4) { i ->
            // Two on each side; the antenna is in the middle.
            val p = part(t, 2_600, i, 4); val angle = listOf(-2.9, -2.35, -.8, -.25)[i]
            val at = Offset(cx + cos(angle).toFloat() * s * .44f, s * .42f + sin(angle).toFloat() * s * .34f)
            spark(at, s * .045f * sin(p * PI).toFloat(), (if (i % 2 == 0) c.spark else Color(0xFFFFC857)).copy(alpha = alpha))
        }
        TinyEffect.CONFETTI -> repeat(16) { i ->
            val p = part(t, 2_400, i * 7 % 16, 16); val x = ((i * 61) % 100) / 100f
            val at = Offset(s * (.02f + .96f * x) + s * .03f * sin(p * 9 + i), s * (1.02f * p - .04f))
            val color = CONFETTI[i % CONFETTI.size].copy(alpha = alpha * (1 - p * p))
            rotate(p * 540 + i * 40, at) { drawRoundRect(color, at - Offset(s * .013f, s * .02f), Size(s * .026f, s * .04f), CornerRadius(s * .006f)) }
        }
        TinyEffect.QUESTION -> {
            val bob = sin(t * 2 * PI / 1_800).toFloat() * s * .012f
            val at = Offset(cx + s * .335f, s * .20f + bob)
            val ink = c.spark.copy(alpha = alpha)
            drawArc(ink, 190f, 215f, false, at - Offset(s * .038f, s * .08f), Size(s * .076f, s * .076f), style = Stroke(s * .024f, cap = StrokeCap.Round))
            drawLine(ink, at + Offset(s * .004f, -s * .004f), at + Offset(0f, s * .016f), s * .024f, StrokeCap.Round)
            drawCircle(ink, s * .015f, at + Offset(0f, s * .052f))
        }
        TinyEffect.ZZZ -> repeat(3) { i ->
            val p = part(t, 4_200, i, 3); val r = s * (.018f + .032f * p)
            val at = Offset(cx + s * (.25f + .16f * p) + s * .015f * sin(p * 8), s * (.24f - .2f * p))
            drawPath(Path().apply {
                moveTo(at.x - r, at.y - r); lineTo(at.x + r, at.y - r); lineTo(at.x - r, at.y + r); lineTo(at.x + r, at.y + r)
            }, c.spark.copy(alpha = alpha * sin(p * PI).toFloat()), style = Stroke(s * .015f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        TinyEffect.HEARTS -> repeat(4) { i ->
            val p = part(t, 2_800, i, 4); val side = if (i % 2 == 0) -1 else 1
            heart(Offset(cx + side * s * (.27f + .1f * p) + s * .02f * sin(p * 7 + i), s * (.34f - .3f * p)), s * (.022f + .022f * sin(p * PI).toFloat()), HEART.copy(alpha = alpha * sin(p * PI).toFloat()))
        }
        // Numbers of a model streaming in.
        TinyEffect.WEIGHTS -> repeat(10) { i ->
            val p = part(t, 1_800, i, 10); val angle = i * 2 * PI / 10 + t / 2_600.0
            val r = s * (.52f - .24f * p)
            val at = Offset(face.x + cos(angle).toFloat() * r, face.y + sin(angle).toFloat() * r * .85f)
            drawCircle((if (i % 2 == 0) c.top else c.spark).copy(alpha = alpha * sin(p * PI).toFloat()), s * .018f * (1 - .4f * p), at)
        }
        TinyEffect.ALERT -> {
            val bob = 1 + .14f * sin(t * 2 * PI / 520).toFloat()
            val at = Offset(cx + s * .345f, s * .16f)
            val ink = Color(0xFFFF7B5C).copy(alpha = alpha)
            drawLine(ink, at - Offset(0f, s * .055f * bob), at + Offset(0f, s * .02f), s * .03f, StrokeCap.Round)
            drawCircle(ink, s * .018f, at + Offset(0f, s * .066f))
        }
        TinyEffect.SWEAT -> repeat(2) { i ->
            val p = part(t, 2_300, i, 2); val side = if (i == 0) -1 else 1
            val at = Offset(cx + side * s * (.335f + .02f * p), s * (.27f + .2f * p)); val r = s * .026f * sin(p * PI).toFloat()
            drawPath(Path().apply {
                moveTo(at.x, at.y - 2.1f * r); quadraticTo(at.x + 1.3f * r, at.y - .2f * r, at.x + r, at.y + .3f * r)
                quadraticTo(at.x, at.y + 1.7f * r, at.x - r, at.y + .3f * r); quadraticTo(at.x - 1.3f * r, at.y - .2f * r, at.x, at.y - 2.1f * r); close()
            }, Color(0xFF63B8F5).copy(alpha = alpha * .95f))
        }
        TinyEffect.BULB -> {
            val glow = .6f + .4f * sin(t * 2 * PI / 1_300).toFloat()
            val at = Offset(cx + s * .355f, s * .17f); val r = s * .048f; val warm = Color(0xFFFFC857)
            drawCircle(warm.copy(alpha = alpha * .28f * glow), r * 2f, at)
            drawCircle(warm.copy(alpha = alpha), r, at)
            drawRoundRect(c.line.copy(alpha = alpha), at + Offset(-r * .45f, r * .85f), Size(r * .9f, r * .7f), CornerRadius(r * .2f))
            for (i in -1..1) {
                val angle = -PI / 2 + i * .75
                val way = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                drawLine(warm.copy(alpha = alpha * glow), at + way * (r * 1.5f), at + way * (r * 2f), s * .014f, StrokeCap.Round)
            }
        }
        TinyEffect.PAINT -> repeat(6) { i ->
            val p = part(t, 2_400, i, 6)
            val at = Offset(cx + s * (.41f + .07f * sin(i * 2.1f)), s * (.62f - .45f * p) + s * .03f * abs(sin(i * 1.7f)))
            drawCircle(CONFETTI[i % CONFETTI.size].copy(alpha = alpha * sin(p * PI).toFloat()), s * (.014f + .012f * (i % 3)), at)
        }
    }
}

private fun DrawScope.spark(at: Offset, r: Float, color: Color) {
    if (r <= 0f) return
    val n = r * .2f
    drawPath(Path().apply {
        moveTo(at.x, at.y - r); quadraticTo(at.x + n * .4f, at.y - n * .4f, at.x + r, at.y); quadraticTo(at.x + n * .4f, at.y + n * .4f, at.x, at.y + r)
        quadraticTo(at.x - n * .4f, at.y + n * .4f, at.x - r, at.y); quadraticTo(at.x - n * .4f, at.y - n * .4f, at.x, at.y - r); close()
    }, color)
}

private fun DrawScope.heart(at: Offset, r: Float, color: Color) = drawPath(Path().apply {
    moveTo(at.x, at.y + r)
    cubicTo(at.x - r * 1.7f, at.y - r * .1f, at.x - r * .9f, at.y - r * 1.4f, at.x, at.y - r * .45f)
    cubicTo(at.x + r * .9f, at.y - r * 1.4f, at.x + r * 1.7f, at.y - r * .1f, at.x, at.y + r)
}, color)
