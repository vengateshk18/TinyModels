package com.ai.tinymodels.core.ui

import android.os.SystemClock
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import com.ai.tinymodels.core.ui.tiny.rememberMotionAllowed
import kotlinx.coroutines.delay

/** Decorations move 25 times a second. Slow glows look the same as with 60, for less than half the work. */
internal const val DECOR_BEAT_MS = 40L

/** Time to the next shared beat. Every loop waits for the same ones, so together they cost one drawing. */
internal fun decorWait(now: Long): Long = DECOR_BEAT_MS - now % DECOR_BEAT_MS

/** Position between 0 and 1. With [reverse] it swings back instead of starting over. */
internal fun decorFraction(time: Long, period: Int, reverse: Boolean): Float {
    val laps = time.toFloat() / period
    val lap = laps.toInt()
    return if (reverse && lap % 2 == 1) 1 - (laps - lap) else laps - lap
}

/**
 * An endless movement for things that only decorate a screen people keep open. Read the value while
 * drawing or in a graphicsLayer, never while composing. It stands still when animations are switched off.
 */
@Composable
internal fun rememberDecorLoop(period: Int, reverse: Boolean = false, easing: Easing = LinearEasing): State<Float> {
    val value = remember { mutableFloatStateOf(0f) }
    if (rememberMotionAllowed()) LaunchedEffect(period, reverse, easing) {
        val start = SystemClock.uptimeMillis()
        while (true) {
            delay(decorWait(SystemClock.uptimeMillis()))
            withInfiniteAnimationFrameMillis { value.floatValue = easing.transform(decorFraction(SystemClock.uptimeMillis() - start, period, reverse)) }
        }
    }
    return value
}
