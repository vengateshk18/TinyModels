package com.ai.tinymodels.core.ads

import android.content.SharedPreferences

/**
 * Only a successful in-progress → finished save advances the counter. Reading a
 * result from history is never a completion. Keep the latest ID in memory for
 * rotation, but never carry an ad opportunity into another process.
 */
internal class GameFinishCounter(private val prefs: SharedPreferences) {
    private var latestId: String? = null
    private var finished = prefs.getInt(FINISHED, 0)

    init {
        // Upgrades keep the total and impression limits, not a key for every old game.
        val legacy = prefs.all.keys.filter { it.startsWith("game:") }
        if (legacy.isNotEmpty()) {
            val editor = prefs.edit()
            legacy.forEach { editor.remove(it) }
            editor.apply()
        }
    }

    @Synchronized
    fun recordFinished(gameId: String) {
        if (gameId == latestId) return
        finished++
        latestId = try {
            prefs.edit().putInt(FINISHED, finished).apply()
            gameId
        } catch (_: RuntimeException) {
            // The game is already saved. Skip this ad rather than reporting a failed move.
            null
        }
    }

    @Synchronized
    fun ordinalFor(gameId: String?): Int = if (gameId != null && gameId == latestId) finished else 0

    private companion object {
        const val FINISHED = "finished"
    }
}
