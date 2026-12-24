package com.ai.tinymodels.feature.chat.model

import kotlin.math.abs

/** What the loading mascot is doing. Derived only from what the engine reports. */
enum class MascotMood { WAKING, READING, THINKING, HAPPY }

/** The first progress the engine reports; before it the mascot is still waking up. */
private const val FIRST_MILESTONE = 0.1f

/**
 * Same honesty contract as [modelLoadVisual]: the mascot "reads" only while progress is measured,
 * and "thinks" through the engine's unmeasurable blocking span instead of pretending to speed up.
 */
fun mascotMood(progress: Float, stage: ModelLoadProgress.LoadStage): MascotMood =
    when (modelLoadVisual(progress, stage)) {
        ModelLoadVisual.COMPLETE -> MascotMood.HAPPY
        ModelLoadVisual.WORKING -> MascotMood.THINKING
        ModelLoadVisual.DETERMINATE -> if (progress < FIRST_MILESTONE) MascotMood.WAKING else MascotMood.READING
    }

/** Eye openness in 0..1: open, with one short blink at the end of every [periodMs]. */
fun mascotEyeOpenness(timeMs: Long, periodMs: Long = 3400, blinkMs: Long = 180): Float {
    val phase = Math.floorMod(timeMs, periodMs)
    val blinkStart = periodMs - blinkMs
    if (phase < blinkStart) return 1f
    val x = (phase - blinkStart).toFloat() / blinkMs
    return abs(2f * x - 1f).coerceIn(0f, 1f)
}

/** Which loading tip to show after [elapsedMs]; tips change every [periodMs] and wrap. */
fun loadingTipIndex(elapsedMs: Long, count: Int, periodMs: Long = 4200): Int {
    if (count <= 0 || elapsedMs < 0) return 0
    return ((elapsedMs / periodMs) % count).toInt()
}

/** Progress 0..1 of weight particle [index] along its path into the mascot, staggered evenly. */
fun weightParticlePhase(timeMs: Long, index: Int, count: Int, cycleMs: Long = 1800): Float {
    val offset = cycleMs * index / count.coerceAtLeast(1)
    return Math.floorMod(timeMs + offset, cycleMs).toFloat() / cycleMs
}
