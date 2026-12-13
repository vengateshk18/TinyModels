package com.ai.tinymodels.feature.startup

/** Authorization is scoped to a foreground session and never saved or restored. */
internal class AppEntrySession private constructor(
    val generation: Long,
    private val authorized: Boolean
) {
    constructor() : this(0L, false)

    fun canShowContent(lockEnabled: Boolean): Boolean = !lockEnabled || authorized

    fun unlocked(forGeneration: Long): AppEntrySession =
        if (forGeneration == generation) AppEntrySession(generation, true) else this

    fun backgrounded(): AppEntrySession = AppEntrySession(generation + 1L, false)
}
