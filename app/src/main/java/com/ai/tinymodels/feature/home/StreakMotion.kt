package com.ai.tinymodels.feature.home

import kotlin.math.PI
import kotlin.math.sin

/** Height multiplier for the streak flame tip; [phase] is a 0..1 loop position. */
internal fun streakPulse(phase: Float): Float =
    (1.0 + 0.09 * sin(phase * 2.0 * PI)).toFloat()

/** Sideways displacement of the flame tip in the icon viewport. */
internal fun streakSway(phase: Float): Float {
    val angle = phase * 2.0 * PI
    return (1.55 * sin(2.0 * angle) + 0.7 * sin(3.0 * angle)).toFloat()
}
