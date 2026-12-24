package com.ai.tinymodels.feature.imagegen

/** The studio has two pages: pick a model, then create with it. */
internal enum class StudioPage { Hub, Create }

/**
 * Where the studio opens. A running render always shows its progress. Otherwise the hub is the
 * home, and the create page opens straight away only when the user came to create (a chosen
 * model, a benchmark, a repeated recipe or a finished result) and has a model to create with.
 */
internal fun studioStartPage(
    hasInstalledModel: Boolean,
    modelsOnly: Boolean,
    wantsCreate: Boolean,
    running: Boolean,
): StudioPage = when {
    running -> StudioPage.Create
    hasInstalledModel && !modelsOnly && wantsCreate -> StudioPage.Create
    else -> StudioPage.Hub
}

internal enum class StudioBackStep { Leave, ToHub, ConfirmStop, ShowStatus }

internal fun studioBackStep(page: StudioPage, phase: StudioPhase?): StudioBackStep = when (studioBackAction(phase)) {
    StudioBackAction.ConfirmStop -> StudioBackStep.ConfirmStop
    StudioBackAction.ShowStatus -> StudioBackStep.ShowStatus
    StudioBackAction.Leave -> if (page == StudioPage.Create) StudioBackStep.ToHub else StudioBackStep.Leave
}

/** The friendly line under the progress canvas. */
internal enum class StudioWait {
    WakingUp, LoadingMemory, SitTight, Sketching, OnDevice, Colors, Details, AlmostThere, Checking, Saving, Stopping,
}

private val loadingLines = listOf(StudioWait.WakingUp, StudioWait.LoadingMemory)
private val earlyLines = listOf(StudioWait.SitTight, StudioWait.Sketching, StudioWait.OnDevice)
private val middleLines = listOf(StudioWait.Colors, StudioWait.Details, StudioWait.SitTight)

/** [tick] advances every few seconds; [fraction] is measured progress, null before the first step. */
internal fun studioWaitMessage(phase: StudioPhase, fraction: Float?, tick: Int): StudioWait {
    fun List<StudioWait>.at(index: Int) = this[Math.floorMod(index, size)]
    return when (phase) {
        StudioPhase.LOADING -> loadingLines.at(tick)
        StudioPhase.CHECKING -> StudioWait.Checking
        StudioPhase.SAVING -> StudioWait.Saving
        StudioPhase.CANCELLING -> StudioWait.Stopping
        StudioPhase.GENERATING -> when {
            fraction != null && fraction >= .75f -> StudioWait.AlmostThere
            fraction != null && fraction >= .34f -> middleLines.at(tick)
            else -> earlyLines.at(tick)
        }
    }
}
