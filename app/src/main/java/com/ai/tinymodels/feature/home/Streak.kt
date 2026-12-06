package com.ai.tinymodels.feature.home

/** Consecutive active days ending today (or yesterday, while today is still open). */
object Streak {

    fun current(dayCounts: List<Int>): Int {
        if (dayCounts.isEmpty()) return 0
        var index = dayCounts.lastIndex
        // Today may still be empty without breaking the streak; start at
        // yesterday in that case.
        if (dayCounts[index] == 0) index--
        var streak = 0
        while (index >= 0 && dayCounts[index] > 0) {
            streak++
            index--
        }
        return streak
    }
}
