package com.ai.tinymodels.domain.games

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameStatsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 10)
    private val small = GameModelFile("org/small", "small.task")
    private val large = GameModelFile("org/large", "large.task")

    private fun record(outcome: GameOutcome, daysAgo: Long, model: GameModelFile = small, minute: Long = 0,
                       kind: GameKind = GameKind.XO): GameRecord {
        val time = today.minusDays(daysAgo).atStartOfDay(zone).toInstant().toEpochMilli() + minute * 60_000
        return GameRecord("$outcome-$daysAgo-$minute-${model.modelId}", kind, model, outcome, time, time)
    }

    @Test
    fun `totals and win rate ignore unfinished games`() {
        val stats = GameStats.from(listOf(
            record(GameOutcome.WIN, 0), record(GameOutcome.LOSS, 0, minute = 1), record(GameOutcome.DRAW, 1),
            record(GameOutcome.WIN, 2), record(GameOutcome.IN_PROGRESS, 0, minute = 2)
        ), today, zone)
        assertEquals(4, stats.played)
        assertEquals(2, stats.wins)
        assertEquals(1, stats.losses)
        assertEquals(1, stats.draws)
        assertEquals(50, stats.winRate)
    }

    @Test
    fun `each model gets its own record sorted by games played`() {
        val stats = GameStats.from(listOf(
            record(GameOutcome.WIN, 0, large), record(GameOutcome.LOSS, 0, small, 1),
            record(GameOutcome.WIN, 1, small), record(GameOutcome.WIN, 2, small)
        ), today, zone)
        assertEquals(listOf(small, large), stats.perModel.map(ModelRecord::model))
        assertEquals(67, stats.perModel.first().winRate)
        assertEquals(100, stats.perModel.last().winRate)
    }

    @Test
    fun `daily streak counts consecutive days ending today or yesterday`() {
        val active = GameStats.from(listOf(
            record(GameOutcome.LOSS, 0), record(GameOutcome.WIN, 1), record(GameOutcome.DRAW, 2),
            record(GameOutcome.WIN, 4), record(GameOutcome.WIN, 5), record(GameOutcome.WIN, 6), record(GameOutcome.WIN, 7)
        ), today, zone)
        assertEquals(3, active.dayStreak)
        assertEquals(4, active.bestDayStreak)
        assertTrue(active.playedToday)

        val yesterday = GameStats.from(listOf(record(GameOutcome.WIN, 1), record(GameOutcome.WIN, 2)), today, zone)
        assertEquals(2, yesterday.dayStreak)
        assertFalse(yesterday.playedToday)

        val broken = GameStats.from(listOf(record(GameOutcome.WIN, 2)), today, zone)
        assertEquals(0, broken.dayStreak)
    }

    @Test
    fun `win streak runs back from the latest finished game`() {
        val stats = GameStats.from(listOf(
            record(GameOutcome.WIN, 0, minute = 5), record(GameOutcome.IN_PROGRESS, 0, minute = 6),
            record(GameOutcome.WIN, 0, minute = 4), record(GameOutcome.DRAW, 0, minute = 3), record(GameOutcome.WIN, 0, minute = 2)
        ), today, zone)
        assertEquals(2, stats.winStreak)
    }

    @Test
    fun `games are counted per kind`() {
        val stats = GameStats.from(listOf(
            record(GameOutcome.WIN, 0, kind = GameKind.WORDS), record(GameOutcome.LOSS, 0, minute = 1, kind = GameKind.WORDS),
            record(GameOutcome.WIN, 0, minute = 2)
        ), today, zone)
        assertEquals(mapOf(GameKind.WORDS to 2, GameKind.XO to 1), stats.perKind)
    }

    @Test
    fun `no games means empty stats`() {
        val stats = GameStats.from(emptyList(), today, zone)
        assertEquals(0, stats.played)
        assertEquals(0, stats.winRate)
        assertEquals(0, stats.dayStreak)
        assertTrue(stats.perModel.isEmpty())
    }

    @Test
    fun `solving the daily challenge counts as a game day without counting as a game`() {
        val stats = GameStats.from(listOf(record(GameOutcome.WIN, 2)), today, zone, setOf(today, today.minusDays(1)))
        assertEquals(3, stats.dayStreak)
        assertEquals(3, stats.bestDayStreak)
        assertTrue(stats.playedToday)
        assertEquals(1, stats.played)

        val onlyChallenges = GameStats.from(emptyList(), today, zone, setOf(today.minusDays(1)))
        assertEquals(1, onlyChallenges.dayStreak)
        assertFalse(onlyChallenges.playedToday)
        assertEquals(0, onlyChallenges.played)
    }
}
