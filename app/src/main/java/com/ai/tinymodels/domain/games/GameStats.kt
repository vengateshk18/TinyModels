package com.ai.tinymodels.domain.games

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class ModelRecord(val model: GameModelFile, val played: Int, val wins: Int, val losses: Int, val draws: Int) {
    val winRate: Int get() = percent(wins, played)
}

/** Totals, streaks and per-model records across every finished game. */
data class GameStats(
    val played: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val winRate: Int = 0,
    /** Consecutive days with a finished game, ending today or yesterday. */
    val dayStreak: Int = 0,
    val bestDayStreak: Int = 0,
    val playedToday: Boolean = false,
    /** Wins in a row counted back from the latest finished game. */
    val winStreak: Int = 0,
    val perModel: List<ModelRecord> = emptyList(),
    val perKind: Map<GameKind, Int> = emptyMap()
) {
    companion object {
        /** [challengeDays] keep the day streak alive but are not games, so they change no totals. */
        fun from(records: List<GameRecord>, today: LocalDate, zone: ZoneId, challengeDays: Set<LocalDate> = emptySet()): GameStats {
            val finished = records.filter { it.outcome != GameOutcome.IN_PROGRESS }
            if (finished.isEmpty() && challengeDays.isEmpty()) return GameStats()
            val wins = finished.count { it.outcome == GameOutcome.WIN }
            val days = finished.map { Instant.ofEpochMilli(it.updatedAt).atZone(zone).toLocalDate() }
                .toSortedSet().apply { addAll(challengeDays) }
            return GameStats(
                played = finished.size,
                wins = wins,
                losses = finished.count { it.outcome == GameOutcome.LOSS },
                draws = finished.count { it.outcome == GameOutcome.DRAW },
                winRate = percent(wins, finished.size),
                dayStreak = currentStreak(days, today),
                bestDayStreak = bestStreak(days),
                playedToday = today in days,
                winStreak = finished.sortedByDescending(GameRecord::updatedAt)
                    .takeWhile { it.outcome == GameOutcome.WIN }.size,
                perModel = finished.groupBy(GameRecord::model).map { (model, games) ->
                    ModelRecord(
                        model, games.size,
                        wins = games.count { it.outcome == GameOutcome.WIN },
                        losses = games.count { it.outcome == GameOutcome.LOSS },
                        draws = games.count { it.outcome == GameOutcome.DRAW }
                    )
                }.sortedWith(compareByDescending<ModelRecord> { it.played }.thenByDescending { it.winRate }),
                perKind = finished.groupingBy(GameRecord::kind).eachCount()
            )
        }

        private fun currentStreak(days: Set<LocalDate>, today: LocalDate): Int {
            var day = if (today in days) today else today.minusDays(1)
            var streak = 0
            while (day in days) {
                streak++
                day = day.minusDays(1)
            }
            return streak
        }

        private fun bestStreak(days: Collection<LocalDate>): Int {
            var best = 0
            var run = 0
            var previous: LocalDate? = null
            for (day in days.sorted()) {
                run = if (previous != null && previous.plusDays(1) == day) run + 1 else 1
                best = maxOf(best, run)
                previous = day
            }
            return best
        }
    }
}

private fun percent(part: Int, whole: Int): Int = if (whole <= 0) 0 else (part * 100f / whole).roundToInt()
