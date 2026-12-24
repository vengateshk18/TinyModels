package com.ai.tinymodels.feature.tiny

import androidx.compose.ui.semantics.contentDescription
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import androidx.compose.ui.unit.Density
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.ui.rememberHaptics
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.tinyReaction
import com.ai.tinymodels.domain.tiny.TinyAction
import com.ai.tinymodels.domain.tiny.TinyDay
import com.ai.tinymodels.domain.tiny.TinyLine
import com.ai.tinymodels.domain.tiny.tinyLines
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay

/** How long a mood from something Tiny said lasts before it just stands there again. */
private const val MOOD_MS = 7_000L
private const val REACTION_MS = 1_900L

/** Tiny at home: greets, points at something useful, and enjoys being touched. */
@Composable
internal fun TinyHomeCard(
    hasModel: Boolean, hot: Boolean, batteryLow: Boolean, canPaint: Boolean,
    onAction: (TinyAction) -> Unit, onWardrobe: () -> Unit, viewModel: TinyViewModel = hiltViewModel()
) {
    val memory by viewModel.memory.collectAsStateWithLifecycle()
    val known = memory
    val lines = remember(known, hasModel, hot, batteryLow, canPaint) {
        tinyLines(
            TinyDay(
                LocalTime.now().hour, LocalDate.now(), hasModel, hot, batteryLow, known?.streak ?: 0, known?.solvedToday == true,
                // Not counted yet: do not suggest what may have been tried long ago.
                known?.progress?.documents ?: 1, known?.progress?.images ?: 1, canPaint
            )
        )
    }
    TinyScene(lines, known?.streak ?: 0, LocalTime.now().hour, onAction, onWardrobe)
}

@Composable
internal fun TinyScene(lines: List<TinyLine>, streak: Int, hour: Int, onAction: (TinyAction) -> Unit, onWardrobe: () -> Unit) {
    val haptics = rememberHaptics()
    var turn by rememberSaveable { mutableIntStateOf(0) }
    var touches by remember { mutableIntStateOf(0) }
    var reaction by remember { mutableStateOf<TinyMood?>(null) }
    val line = if (reaction == TinyMood.LOVE) TinyLine.TICKLE else lines[turn % lines.size]
    var mood by remember { mutableStateOf(line.mood) }
    LaunchedEffect(line) {
        mood = line.mood
        // Tired moods stay as long as their reason does.
        if (line.mood == TinyMood.SLEEPY) return@LaunchedEffect
        delay(MOOD_MS)
        mood = TinyMood.IDLE
    }
    LaunchedEffect(touches) {
        if (touches == 0) return@LaunchedEffect
        reaction = tinyReaction(touches - 1)
        delay(REACTION_MS)
        reaction = null
        turn++
    }
    val sky = SkyColors.at(hour)
    val press = remember { MutableInteractionSource() }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), color = sky.bottom) {
        Box(Modifier.heightIn(min = 164.dp)) {
            // Daylight is softened on a dark screen, where it would glare.
            val dim = if (MaterialTheme.colorScheme.surface.luminance() < .3f && !sky.night) .16f else 0f
            Canvas(Modifier.matchParentSize()) {
                drawSky(sky)
                if (dim > 0f) drawRect(Color(0xFF10122A), alpha = dim)
            }
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 14.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val name = stringResource(R.string.tiny_name)
                Tiny(
                    reaction ?: mood,
                    Modifier.size(138.dp).clickable(press, null, onClickLabel = stringResource(R.string.tiny_touch), role = Role.Button) {
                        haptics.tick()
                        touches++
                    }.semantics { contentDescription = name }
                )
                Box(Modifier.weight(1f).padding(end = 26.dp), contentAlignment = Alignment.CenterStart) {
                    AnimatedContent(line, transitionSpec = {
                        (fadeIn(tween(220, 80)) + scaleIn(spring(.62f, Spring.StiffnessMedium), .86f)) togetherWith fadeOut(tween(110))
                    }, contentAlignment = Alignment.CenterStart, label = "What Tiny says") { said ->
                        SpeechBubble(said, streak, onAction)
                    }
                }
            }
            IconButton(onWardrobe, Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                Icon(Icons.Filled.Checkroom, stringResource(R.string.tiny_title), Modifier.size(20.dp), tint = sky.ink.copy(alpha = .8f))
            }
        }
    }
}

@Composable
private fun SpeechBubble(line: TinyLine, streak: Int, onAction: (TinyAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tail = with(density) { 9.dp.toPx() }
    val shape = remember(density) {
        GenericShape { size, _ ->
            val round = CornerRadius(20f * density.density)
            addRoundRect(RoundRect(Rect(tail, 0f, size.width, size.height), round))
            val middle = size.height * .5f
            moveTo(tail + 1, middle - tail); lineTo(0f, middle + tail * .3f); lineTo(tail + 1, middle + tail); close()
        }
    }
    val text = line.text(streak)
    val content: @Composable () -> Unit = {
        Row(Modifier.padding(start = 22.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text, Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (line.action != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = colors.primary)
        }
    }
    val action = line.action
    if (action == null) Surface(shape = shape, color = colors.surface, content = content)
    else Surface({ onAction(action) }, shape = shape, color = colors.surface, content = content)
}

@Composable
private fun TinyLine.text(streak: Int): String = when (this) {
    TinyLine.HOT -> stringResource(R.string.tiny_say_hot)
    TinyLine.LOW_BATTERY -> stringResource(R.string.tiny_say_low_battery)
    TinyLine.NO_MODEL -> stringResource(R.string.tiny_say_no_model)
    TinyLine.HOLIDAYS -> stringResource(R.string.tiny_say_holidays)
    TinyLine.NEW_YEAR -> stringResource(R.string.tiny_say_new_year)
    TinyLine.MORNING -> stringResource(R.string.tiny_say_morning)
    TinyLine.AFTERNOON -> stringResource(R.string.tiny_say_afternoon)
    TinyLine.EVENING -> stringResource(R.string.tiny_say_evening)
    TinyLine.NIGHT -> stringResource(R.string.tiny_say_night)
    TinyLine.STREAK -> pluralStringResource(R.plurals.tiny_say_streak, streak, streak)
    TinyLine.CHALLENGE -> stringResource(R.string.tiny_say_challenge)
    TinyLine.SOLVED -> stringResource(R.string.tiny_say_solved)
    TinyLine.DOCUMENT -> stringResource(R.string.tiny_say_document)
    TinyLine.IMAGE -> stringResource(R.string.tiny_say_image)
    TinyLine.VOICE -> stringResource(R.string.tiny_say_voice)
    TinyLine.PRIVATE -> stringResource(R.string.tiny_say_private)
    TinyLine.OFFLINE -> stringResource(R.string.tiny_say_offline)
    TinyLine.JOKE -> stringResource(R.string.tiny_say_joke)
    TinyLine.TICKLE -> stringResource(R.string.tiny_say_tickle)
}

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

@Preview(widthDp = 400, heightDp = 900)
@Composable
internal fun TinyScenesPreview() = TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
    Column(Modifier.background(MaterialTheme.colorScheme.background).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TinyScene(listOf(TinyLine.MORNING), 0, 7, {}, {})
        TinyScene(listOf(TinyLine.DOCUMENT), 0, 12, {}, {})
        TinyScene(listOf(TinyLine.STREAK), 12, 18, {}, {})
        TinyScene(listOf(TinyLine.NIGHT), 0, 23, {}, {})
    }
}

@Preview(widthDp = 330, heightDp = 420, locale = "ta", fontScale = 1.5f)
@Composable
internal fun TinySceneLargeTextPreview() = TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
        Column(Modifier.background(MaterialTheme.colorScheme.background).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TinyScene(listOf(TinyLine.HOT), 0, 12, {}, {})
        }
    }
}
