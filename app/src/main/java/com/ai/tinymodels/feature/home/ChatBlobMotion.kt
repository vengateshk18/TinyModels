package com.ai.tinymodels.feature.home

import kotlin.math.PI
import kotlin.math.sin

/** Pure motion curves for [ChatBlobEmblem]; every phase or time is a 0..1 loop position. */
internal object ChatBlobMotion {
    private const val TWO_PI = 2f * PI.toFloat()
    private const val HOP_LENGTH = .3f
    private const val HOP_STAGGER = .18f

    /** Blob radius relative to its resting size at angle [theta]; two waves drift in opposite directions. */
    fun radius(theta: Float, time: Float): Float =
        1f + .055f * sin(3f * theta + TWO_PI * time) + .035f * sin(5f * theta - TWO_PI * 2f * time)

    /** Height of typing dot [index] from 0 (resting) to 1 (top of its hop); dots hop in turn. */
    fun dotLift(phase: Float, index: Int): Float {
        val local = phase - index * HOP_STAGGER
        return if (local in 0f..HOP_LENGTH) sin(PI.toFloat() * local / HOP_LENGTH).coerceIn(0f, 1f) else 0f
    }

    /** Brightness of sparkle [index] from 0 to 1; each sparkle is offset so they never pulse together. */
    fun twinkle(phase: Float, index: Int): Float {
        val wave = .5f + .5f * sin(TWO_PI * (phase + index * .37f))
        return (wave * wave).coerceIn(0f, 1f)
    }
}
