package com.ai.tinymodels.feature.imagegen

internal enum class StudioMotionStage { Setup, Editing, Preparing, Drawing, Still }

internal fun studioCycleMillis(stage: StudioMotionStage, scale: Float, benchmark: Boolean): Long? {
    if (benchmark || !scale.isFinite() || scale <= 0f) return null
    val baseMillis = when (stage) {
        StudioMotionStage.Setup -> 9_600
        StudioMotionStage.Editing -> 13_000
        StudioMotionStage.Preparing -> 8_000
        StudioMotionStage.Drawing -> 5_200
        StudioMotionStage.Still -> return null
    }
    return (baseMillis * scale).toLong().coerceIn(600L, 120_000L)
}

// The engine starts at zero. For a one-step model, entering Drawing does not mean the step finished.
internal fun studioProgressFraction(completed: Int, total: Int): Float? =
    if (total > 0) completed.coerceIn(0, total).toFloat() / total else null

/**
 * What the progress ring and bar show. Null keeps them spinning: until a step has completed
 * there is nothing measured to show, and a static 0% looks frozen.
 */
internal fun studioShownProgress(generating: Boolean, completed: Int, total: Int): Float? =
    if (generating && completed > 0) studioProgressFraction(completed, total) else null

internal enum class StudioBackAction { Leave, ConfirmStop, ShowStatus }

internal fun studioBackAction(phase: StudioPhase?): StudioBackAction = when (phase) {
    null -> StudioBackAction.Leave
    StudioPhase.LOADING, StudioPhase.GENERATING, StudioPhase.CHECKING -> StudioBackAction.ConfirmStop
    StudioPhase.CANCELLING, StudioPhase.SAVING -> StudioBackAction.ShowStatus
}

internal fun studioCompletedSteps(completed: Int, total: Int): Int? =
    if (total > 0 && completed > 0) completed.coerceAtMost(total) else null

internal enum class StudioGenerateBlocker { ServerSharing, LocalWork, ModelMissing, CheckingDevice, DeviceFit, PromptMissing, InvalidSeed }

internal fun studioGenerateBlocker(
    busy: Boolean,
    ready: Boolean,
    fit: ImageModelFit?,
    benchmark: Boolean,
    hasPrompt: Boolean,
    validSeed: Boolean,
    serverSharing: Boolean = false,
): StudioGenerateBlocker? = when {
    serverSharing -> StudioGenerateBlocker.ServerSharing
    busy -> StudioGenerateBlocker.LocalWork
    !ready -> StudioGenerateBlocker.ModelMissing
    fit == null -> StudioGenerateBlocker.CheckingDevice
    !fit.canGenerate -> StudioGenerateBlocker.DeviceFit
    !benchmark && !hasPrompt -> StudioGenerateBlocker.PromptMissing
    !benchmark && !validSeed -> StudioGenerateBlocker.InvalidSeed
    else -> null
}

internal data class StudioResultActions(val canUseRecipe: Boolean, val canUseArtwork: Boolean)

internal fun studioResultActions(operationBusy: Boolean, sharing: Boolean, decoded: Boolean): StudioResultActions {
    val ready = !operationBusy && !sharing
    return StudioResultActions(canUseRecipe = ready, canUseArtwork = ready && decoded)
}
