package com.ai.tinymodels.core.ui

import kotlin.math.roundToLong

/** Eased counter value for the Home number animations. */
object CountUp {

    fun valueAt(progress: Float, target: Long): Long =
        (target * progress.coerceIn(0f, 1f)).roundToLong()
}
