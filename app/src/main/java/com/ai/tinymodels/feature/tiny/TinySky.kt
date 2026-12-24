package com.ai.tinymodels.feature.tiny

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope

/** The light outside at Tiny's place. It follows the clock, not the theme, like a real window. */
internal class SkyColors(val top: Color, val bottom: Color, val hill: Color, val hillBack: Color, val ink: Color, val night: Boolean, val sunHeight: Float) {
    companion object {
        fun at(hour: Int): SkyColors = when (hour) {
            in 5..8 -> SkyColors(Color(0xFFFFC9A8), Color(0xFFFFE9CF), Color(0xFF9CCFA4), Color(0xFFBFE0B8), Color(0xFF4A3B52), false, .62f)
            in 9..16 -> SkyColors(Color(0xFF9AD0FF), Color(0xFFDDF1FF), Color(0xFF8ED19A), Color(0xFFB4E3B2), Color(0xFF24405C), false, .22f)
            in 17..19 -> SkyColors(Color(0xFFB98AE0), Color(0xFFFFB59A), Color(0xFF7D6CA8), Color(0xFFA68BC4), Color(0xFF33224F), false, .66f)
            else -> SkyColors(Color(0xFF161A3A), Color(0xFF353B73), Color(0xFF23284F), Color(0xFF2D3363), Color(0xFFE6E8FF), true, .24f)
        }
    }
}

private val STARS = listOf(.08f to .18f, .2f to .4f, .33f to .12f, .46f to .3f, .57f to .1f, .68f to .36f, .93f to .5f, .82f to .62f, .4f to .55f, .14f to .62f)

internal fun DrawScope.drawSky(colors: SkyColors) {
    drawRect(Brush.verticalGradient(listOf(colors.top, colors.bottom)))
    val light = Offset(size.width * .80f, size.height * colors.sunHeight)
    val r = size.height * .13f
    if (colors.night) {
        for ((index, star) in STARS.withIndex()) drawCircle(Color.White.copy(alpha = .35f + .1f * (index % 4)), size.height * (.006f + .004f * (index % 3)), Offset(star.first * size.width, star.second * size.height))
        drawCircle(Color(0xFFFFF3C9), r, light)
        drawCircle(lerpSky(colors), r * .86f, light + Offset(-r * .42f, -r * .2f))
    } else {
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .55f), Color.Transparent), light, r * 2.6f), r * 2.6f, light)
        drawCircle(Color(0xFFFFE08A), r, light)
        cloud(Offset(size.width * .52f, size.height * .2f), size.height * .075f)
        cloud(Offset(size.width * .95f, size.height * .58f), size.height * .06f)
    }
    drawPath(Path().apply {
        moveTo(0f, size.height * .80f)
        cubicTo(size.width * .3f, size.height * .62f, size.width * .62f, size.height * .94f, size.width, size.height * .70f)
        lineTo(size.width, size.height); lineTo(0f, size.height); close()
    }, colors.hillBack)
    drawPath(Path().apply {
        moveTo(0f, size.height * .86f)
        cubicTo(size.width * .22f, size.height * .80f, size.width * .5f, size.height * .86f, size.width, size.height * .93f)
        lineTo(size.width, size.height); lineTo(0f, size.height); close()
    }, colors.hill)
}

/** The sky's own colour where the moon stands, for the dark part of the crescent. */
private fun lerpSky(colors: SkyColors) = androidx.compose.ui.graphics.lerp(colors.top, colors.bottom, colors.sunHeight)

private fun DrawScope.cloud(at: Offset, r: Float) {
    val white = Color.White.copy(alpha = .75f)
    drawCircle(white, r, at); drawCircle(white, r * .75f, at + Offset(-r * 1.1f, r * .25f)); drawCircle(white, r * .8f, at + Offset(r * 1.1f, r * .2f))
}
