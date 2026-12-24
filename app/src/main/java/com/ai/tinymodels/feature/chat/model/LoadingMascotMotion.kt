package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.ui.tiny.TinyMood

/** The first progress the engine reports; before it the mascot is still waking up. */
private const val FIRST_MILESTONE = 0.1f

/**
 * Same honesty contract as [modelLoadVisual]: the mascot "reads" only while progress is measured,
 * and "thinks" through the engine's unmeasurable blocking span instead of pretending to speed up.
 */
fun mascotMood(progress: Float, stage: ModelLoadProgress.LoadStage): TinyMood =
    when (modelLoadVisual(progress, stage)) {
        ModelLoadVisual.COMPLETE -> TinyMood.CHEER
        ModelLoadVisual.WORKING -> TinyMood.THINKING
        ModelLoadVisual.DETERMINATE -> if (progress < FIRST_MILESTONE) TinyMood.SLEEPY else TinyMood.READING
    }

/** Which loading tip to show after [elapsedMs]; tips change every [periodMs] and wrap. */
fun loadingTipIndex(elapsedMs: Long, count: Int, periodMs: Long = 4200): Int {
    if (count <= 0 || elapsedMs < 0) return 0
    return ((elapsedMs / periodMs) % count).toInt()
}
