package com.ai.tinymodels.feature.startup

/** In memory only. A result or an ad callback can keep a grant, never create one. */
internal class AppEntrySession private constructor(
    val generation: Long,
    private val authorized: Boolean,
    private val handoff: Handoff? = null
) {
    constructor() : this(0L, false)

    private sealed interface Handoff {
        val started: Long

        data class Picker(val requestCode: Int, override val started: Long, val returned: Boolean = false) : Handoff
        data class Ad(override val started: Long) : Handoff
    }

    val hasHandoff: Boolean get() = handoff != null

    fun canShowContent(lockEnabled: Boolean): Boolean = !lockEnabled || authorized

    fun unlocked(forGeneration: Long): AppEntrySession =
        if (forGeneration == generation) AppEntrySession(generation, true) else this

    fun backgrounded(): AppEntrySession = AppEntrySession(generation + 1L, false)

    fun pickerLaunched(requestCode: Int, now: Long): AppEntrySession =
        if (authorized && requestCode >= 0 && handoff == null)
            AppEntrySession(generation, true, Handoff.Picker(requestCode, now)) else this

    fun pickerReturned(requestCode: Int): AppEntrySession =
        if (handoff is Handoff.Picker && handoff.requestCode == requestCode)
            AppEntrySession(generation, authorized, handoff.copy(returned = true)) else this

    fun adStarted(now: Long): AppEntrySession =
        if (authorized && handoff == null) AppEntrySession(generation, true, Handoff.Ad(now)) else this

    fun adBackgrounded(): AppEntrySession = if (handoff is Handoff.Ad) backgrounded() else this

    fun stopped(changingConfigurations: Boolean, now: Long): AppEntrySession = when {
        changingConfigurations && authorized -> this
        handoff != null && handoff.isFresh(now) && !(handoff is Handoff.Picker && handoff.returned) -> this
        else -> backgrounded()
    }

    fun resumed(now: Long): AppEntrySession = when {
        handoff == null -> this
        !handoff.isFresh(now) || (handoff is Handoff.Picker && !handoff.returned) -> backgrounded()
        else -> AppEntrySession(generation, authorized)
    }

    // Bound external UI even on devices that don't report Home while a picker owns the screen.
    private fun Handoff.isFresh(now: Long) = now - started in 0L until 120_000L
}
