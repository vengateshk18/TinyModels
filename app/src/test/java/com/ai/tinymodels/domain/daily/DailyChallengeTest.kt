package com.ai.tinymodels.domain.daily

import com.ai.tinymodels.domain.games.C4Result
import com.ai.tinymodels.domain.games.ConnectFourBoard
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyChallengeTest {
    private val puzzles = DailyPuzzles.parse(File("src/main/assets/daily/connect_four.txt").readText())
    private val today = LocalDate.of(2026, 12, 24)

    @Test
    fun `every shipped puzzle has exactly one winning first move and wins in exactly its count`() {
        assertEquals(400, puzzles.all.size)
        puzzles.all.parallelStream().forEach { puzzle ->
            val board = puzzle.board()
            assertTrue(puzzle.moves, board.humanTurn && board.result == C4Result.IN_PROGRESS)
            assertEquals(puzzle.moves, puzzle.winIn, ForcedWin.movesToWin(board, 3))
            val keys = board.availableColumns.filter { ForcedWin.keepsWin(board, it, puzzle.winIn) }
            assertEquals("${puzzle.moves} has winning moves $keys", 1, keys.size)
        }
    }

    @Test
    fun `weekdays are easier than Friday to Sunday and a year has no repeats`() {
        val year = (0L until 365L).map { today.plusDays(it) }
        year.forEach { day ->
            val hard = day.dayOfWeek in setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
            assertEquals(if (hard) 3 else 2, puzzles.on(day).winIn)
        }
        assertEquals(365, year.map(puzzles::on).distinct().size)
        assertEquals(puzzles.on(today), puzzles.on(today))
    }

    @Test
    fun `dates before 1970 and far ahead still have a puzzle`() {
        puzzles.on(LocalDate.of(1960, 1, 1))
        puzzles.on(LocalDate.of(2200, 1, 1))
    }

    @Test
    fun `playing the winning moves against the best defence solves every puzzle in time`() {
        puzzles.all.parallelStream().forEach { puzzle ->
            var round = ChallengeRound.start(puzzle)
            var steps = 0
            while (!round.solved) {
                val column = round.hint() ?: error("no hint for ${puzzle.moves}")
                val next = round.play(column) as ChallengeMove.Correct
                round = next.round
                steps++
                assertTrue(puzzle.moves, steps <= puzzle.winIn)
            }
            assertEquals(puzzle.moves, puzzle.winIn, steps)
        }
    }

    @Test
    fun `a wrong move is refused and leaves the board as it was`() {
        val round = ChallengeRound.start(puzzles.on(today))
        val wrong = round.board.availableColumns.first { it != round.hint() }
        val move = round.play(wrong) as ChallengeMove.Wrong
        assertNotEquals(round.board, move.shown)
        assertEquals(round.board.moves.length + 1, move.shown.moves.length)
        assertEquals(round.board, round.play(wrong).let { round.board })
    }

    @Test
    fun `a full column is not a move`() {
        val full = ChallengeRound(DailyPuzzle("000000", 3), ConnectFourBoard.restore(true, "000000"), 3)
        assertNull(full.play(0))
    }

    @Test
    fun `progress belongs to one day only`() {
        val progress = ChallengeProgress().missed(today).missed(today).hinted(today)
        assertEquals(2, progress.on(today).misses)
        assertEquals(1, progress.on(today).hints)
        assertEquals(0, progress.on(today.plusDays(1)).misses)
        assertFalse(progress.solvedOn(today))
        val solved = progress.solved(today)
        assertTrue(solved.solvedOn(today))
        assertEquals(2, solved.on(today).misses)
        assertFalse(solved.solvedOn(today.plusDays(1)))
    }

    @Test
    fun `progress survives being saved`() {
        val progress = ChallengeProgress().missed(today).solved(today).solved(today.minusDays(3)).repaired(today.minusDays(1))
        assertEquals(progress, ChallengeProgress.decode(progress.encode()))
        assertEquals(ChallengeProgress(), ChallengeProgress.decode(null))
        assertEquals(ChallengeProgress(), ChallengeProgress.decode("{broken"))
    }

    @Test
    fun `a streak can be repaired for one missed day and once a week`() {
        val active = setOf(today.minusDays(2), today.minusDays(3))
        assertEquals(today.minusDays(1), StreakRepair.missedDay(active, emptySet(), today))
        // Nothing to save: yesterday was played, the streak was one day, or two days were missed.
        assertNull(StreakRepair.missedDay(active + today.minusDays(1), emptySet(), today))
        assertNull(StreakRepair.missedDay(setOf(today.minusDays(2)), emptySet(), today))
        assertNull(StreakRepair.missedDay(setOf(today.minusDays(3), today.minusDays(4)), emptySet(), today))
        // Used within the last week.
        assertNull(StreakRepair.missedDay(active + today.minusDays(4), setOf(today.minusDays(5)), today))
        assertEquals(today.minusDays(1), StreakRepair.missedDay(active, setOf(today.minusDays(8)), today))
    }
}
