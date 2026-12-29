package com.ai.tinymodels.feature.games

import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord

/** Width is the content viewport after the navigation rail and display cutouts. */
internal object GameHubLayout {
    const val MaxWidth = 1120f

    fun columns(width: Float, fontScale: Float): Int =
        ((width.coerceAtMost(MaxWidth) - 20f) / (156f * fontScale.coerceAtLeast(1f) + 12f))
            .toInt().coerceIn(1, 4)

    fun splitHeader(width: Float, fontScale: Float): Boolean =
        width / fontScale.coerceAtLeast(1f) >= 688f

    const val Gap = 12f

    /** A third of a window that is wide enough for all three; otherwise so wide that the next card peeks in. */
    fun dailyCardWidth(width: Float, fontScale: Float): Float {
        val scale = fontScale.coerceAtLeast(1f)
        val third = (width - 2 * Gap) / 3
        return if (third >= 220f * scale) third else minOf(width * .74f, 270f * scale)
    }

    fun splitStats(width: Float, fontScale: Float): Boolean = splitHeader(width, fontScale)
}

internal enum class GameActivityTab(val route: String) {
    STATS("stats"), HISTORY("history");
    companion object {
        fun fromRoute(route: String?): GameActivityTab = entries.firstOrNull { it.route == route } ?: STATS
    }
}

internal enum class GameHistoryFilter {
    ALL, IN_PROGRESS, FINISHED;

    fun select(records: List<GameRecord>): List<GameRecord> = when (this) {
        ALL -> records
        IN_PROGRESS -> records.filter { it.outcome == GameOutcome.IN_PROGRESS }
        FINISHED -> records.filter { it.outcome != GameOutcome.IN_PROGRESS }
    }
}

/** The same ID may occur in different game tables. */
internal fun GameRecord.historyKey(): String = kind.key + ":" + id
