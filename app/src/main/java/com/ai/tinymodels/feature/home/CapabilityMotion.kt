package com.ai.tinymodels.feature.home

import kotlin.math.PI
import kotlin.math.sin

internal fun capabilityPulse(phase: Float): Float =
    (0.5 + 0.5 * sin(phase * 2.0 * PI)).toFloat()
