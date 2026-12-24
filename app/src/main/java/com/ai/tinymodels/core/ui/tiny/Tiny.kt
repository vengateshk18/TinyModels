package com.ai.tinymodels.core.ui.tiny

import com.ai.tinymodels.core.ui.decorWait
import com.ai.tinymodels.core.ui.DECOR_BEAT_MS
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.TinyLook
import com.ai.tinymodels.domain.model.TinyMotion
import com.ai.tinymodels.domain.model.TinyOutfit
import com.ai.tinymodels.domain.model.TinyShell
import kotlinx.coroutines.delay

/** The look the user chose, so every Tiny in the app is the same one. */
val LocalTinyLook = compositionLocalOf { TinyLook() }

private const val CALM_FRAME_MS = 2 * DECOR_BEAT_MS

/** False when the user switched animations off for the whole phone. */
@Composable
internal fun rememberMotionAllowed(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) > 0f
    }
}

/**
 * Tiny, the app's companion. Give it a [mood] and it moves there with a small bounce.
 *
 * It only decorates: text next to it carries the meaning, so screen readers skip it unless the caller
 * adds a description. The clock is read while drawing, so animating never rebuilds the screen, and it
 * stops with the app and with the phone's animation setting.
 */
@Composable
fun Tiny(
    mood: TinyMood,
    modifier: Modifier = Modifier,
    look: TinyLook = LocalTinyLook.current,
    /** Loudness of the voice, 0 to 1, for [TinyMood.TALKING]. */
    energy: () -> Float = { 0f },
    /** For small sizes, below about 56 dp. */
    headOnly: Boolean = false,
    stance: TinyStance = TinyStance.STAND,
    /** False keeps the last pose. For screens with more than one Tiny, so only those in view cost battery. */
    moving: Boolean = true
) {
    val animate = moving && rememberMotionAllowed() && !LocalInspectionMode.current && look.motion != TinyMotion.OFF
    val slowest = if (look.motion == TinyMotion.CALM) CALM_FRAME_MS else 0L
    val clock = remember { mutableLongStateOf(TINY_STILL_MS) }
    val current by rememberUpdatedState(mood)
    if (animate) LaunchedEffect(Unit) {
        val start = withInfiniteAnimationFrameMillis { it } - clock.longValue
        while (true) {
            // Waiting without asking for frames lets the whole phone rest between two drawings.
            val beats = maxOf(current.frameMs, slowest) / DECOR_BEAT_MS
            if (beats > 0) delay(decorWait(SystemClock.uptimeMillis()) + (beats - 1) * DECOR_BEAT_MS)
            withInfiniteAnimationFrameMillis { now -> clock.longValue = now - start }
        }
    }

    // The pose Tiny was in when the mood changed, and how far it has moved on since.
    var from by remember { mutableStateOf<TinyPose?>(null) }
    var shown by remember { mutableStateOf(mood) }
    var leaving by remember { mutableStateOf(mood) }
    val change = remember { Animatable(1f) }
    LaunchedEffect(mood) {
        if (mood == shown) return@LaunchedEffect
        val now = tinyPose(shown, clock.longValue, energy())
        from = from?.takeIf { change.value < 1f }?.let { blend(it, now, change.value) } ?: now
        leaving = shown
        shown = mood
        if (!animate) return@LaunchedEffect
        change.snapTo(0f)
        change.animateTo(1f, spring(dampingRatio = .58f, stiffness = Spring.StiffnessMediumLow))
    }

    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme, look.shell) { TinyColors.of(scheme, look.shell) }
    // Its own layer: otherwise everything around Tiny would be drawn again with every blink.
    Canvas(modifier.graphicsLayer { clip = false }) {
        val t = clock.longValue
        val target = tinyPose(shown, t, energy()).let { if (look.motion == TinyMotion.CALM) calmer(it, shown) else it }
        val progress = change.value
        val pose = from?.takeIf { progress != 1f }?.let { blend(it, target, progress) } ?: target
        val fade = progress.coerceIn(0f, 1f)
        if (fade < 1f && leaving.effect != shown.effect && stance != TinyStance.PEEK) drawTinyEffectOnly(leaving.effect, 1 - fade, t, colors)
        if (stance == TinyStance.PEEK) drawTinyPeek(pose, look, colors)
        else drawTiny(pose, look, colors, t, shown.effect.takeUnless { headOnly } ?: TinyEffect.NONE, fade, headOnly, shadow = stance == TinyStance.STAND)
    }
}

/**
 * Where Tiny is. ON_EDGE stands on the upper edge of a card, without a shadow in the air: let its lower
 * [TINY_SINK] overlap the card. PEEK looks over an edge and holds on to it: the edge is at [TINY_PEEK_EDGE].
 */
enum class TinyStance { STAND, ON_EDGE, PEEK }

/** Part of the size below the soles. */
const val TINY_SINK = .06f

/** Height of the edge in a square of Tiny's size. What is below is only the fingers. */
const val TINY_PEEK_EDGE = .70f

@OptIn(ExperimentalLayoutApi::class)
@Preview(widthDp = 400, heightDp = 860)
@Composable
internal fun TinyMoodsPreview() = TinyModelsTheme(ThemeMode.DARK, AppTheme.DRACULA, dynamicColor = false) {
    FlowRow(Modifier.background(MaterialTheme.colorScheme.background).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TinyMood.entries.forEach {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Tiny(it, Modifier.size(122.dp))
                Text(it.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onBackground)
            }
        }
        Tiny(TinyMood.IDLE, Modifier.size(48.dp), headOnly = true)
        Tiny(TinyMood.THINKING, Modifier.size(32.dp), headOnly = true)
        Tiny(TinyMood.HAPPY, Modifier.size(24.dp), headOnly = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Preview(widthDp = 400, heightDp = 860)
@Composable
internal fun TinyLooksPreview() = TinyModelsTheme(ThemeMode.LIGHT, AppTheme.GITHUB, dynamicColor = false) {
    FlowRow(Modifier.background(MaterialTheme.colorScheme.background).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TinyOutfit.entries.forEachIndexed { index, outfit ->
            Tiny(if (index % 2 == 0) TinyMood.IDLE else TinyMood.HAPPY, Modifier.size(122.dp), TinyLook(TinyShell.entries[index % TinyShell.entries.size], outfit))
        }
    }
}
