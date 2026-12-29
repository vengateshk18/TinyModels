package com.ai.tinymodels.domain.daily

import com.ai.tinymodels.domain.games.C4Result
import com.ai.tinymodels.domain.games.ConnectFourBoard
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A Connect Four position where the player, to move, can force a win in [winIn] of their own moves. */
data class DailyPuzzle(val moves: String, val winIn: Int) {
    fun board(): ConnectFourBoard = ConnectFourBoard.restore(humanFirst = moves.length % 2 == 0, moves = moves)
}

/** The shipped puzzles; everyone gets the same one on the same date. Made by tools/make-daily-puzzles.py. */
class DailyPuzzles private constructor(val all: List<DailyPuzzle>) {
    private val easy = all.filter { it.winIn <= 2 }
    private val hard = all.filter { it.winIn > 2 }

    /** Two-move wins from Monday to Thursday, three-move wins from Friday to Sunday. */
    fun on(date: LocalDate): DailyPuzzle = WeekPlan.pick(date, easy, hard)

    companion object {
        fun parse(text: String) = DailyPuzzles(text.lineSequence().filter(String::isNotBlank).map { line ->
            val (moves, winIn) = line.trim().split(' ')
            DailyPuzzle(moves, winIn.toInt())
        }.toList())
    }
}

/** Easy puzzles from Monday to Thursday, hard ones from Friday to Sunday, each in turn. */
internal object WeekPlan {
    private val FIRST_MONDAY: LocalDate = LocalDate.of(2026, 1, 5)
    private const val DAYS = 7
    private const val HARD_FROM = 4

    fun <T> pick(date: LocalDate, easy: List<T>, hard: List<T>): T {
        val weeks = ChronoUnit.WEEKS.between(FIRST_MONDAY, date.minusDays(date.dayOfWeek.value - 1L))
        val day = date.dayOfWeek.value - 1
        return if (day < HARD_FROM) easy[Math.floorMod(weeks * HARD_FROM + day, easy.size)]
        else hard[Math.floorMod(weeks * (DAYS - HARD_FROM) + day - HARD_FROM, hard.size)]
    }
}

/** Exact answers about short forced wins for the player. Only used for a few moves ahead, so it stays instant. */
object ForcedWin {
    /** The fewest own moves in which the player, to move, can force a win; null when it takes more than [limit]. */
    fun movesToWin(board: ConnectFourBoard, limit: Int): Int? = (1..limit).firstOrNull { canWin(board, it) }

    /** True when playing [column] still forces a win within [moves] own moves, counting this one. */
    fun keepsWin(board: ConnectFourBoard, column: Int, moves: Int): Boolean {
        val next = board.play(column, human = true) ?: return false
        if (next.result == C4Result.HUMAN_WIN) return true
        if (moves <= 1 || next.result != C4Result.IN_PROGRESS) return false
        val replies = next.availableColumns.map { next.play(it, human = false)!! }
        return replies.none { it.result == C4Result.MODEL_WIN } &&
            replies.all { it.result == C4Result.IN_PROGRESS && canWin(it, moves - 1) }
    }

    /** The reply that holds out longest; central columns first so the defence looks natural. */
    fun defend(board: ConnectFourBoard, limit: Int): ConnectFourBoard = board.availableColumns
        .sortedBy { abs(it - ConnectFourBoard.COLUMNS / 2) }
        .map { board.play(it, human = false)!! }
        .maxBy { movesToWin(it, limit) ?: Int.MAX_VALUE }

    private fun canWin(board: ConnectFourBoard, moves: Int): Boolean =
        board.availableColumns.any { board.play(it, human = true)?.result == C4Result.HUMAN_WIN } ||
            (moves > 1 && board.availableColumns.any { keepsWin(board, it, moves) })
}

sealed interface ChallengeMove {
    /** [shown] is the board with the player's disc, [round] continues after the defence has replied. */
    data class Correct(val shown: ConnectFourBoard, val round: ChallengeRound) : ChallengeMove
    /** The win slipped away: [shown] is what the move looked like before it is taken back. */
    data class Wrong(val shown: ConnectFourBoard) : ChallengeMove
}

data class ChallengeRound(val puzzle: DailyPuzzle, val board: ConnectFourBoard, val movesLeft: Int) {
    val solved: Boolean get() = board.result == C4Result.HUMAN_WIN

    /** Null when [column] cannot be played at all. */
    fun play(column: Int): ChallengeMove? {
        if (solved) return null
        val shown = board.play(column, human = true) ?: return null
        if (!ForcedWin.keepsWin(board, column, movesLeft)) return ChallengeMove.Wrong(shown)
        if (shown.result == C4Result.HUMAN_WIN) return ChallengeMove.Correct(shown, copy(board = shown, movesLeft = 0))
        return ChallengeMove.Correct(shown, copy(board = ForcedWin.defend(shown, movesLeft - 1), movesLeft = movesLeft - 1))
    }

    /** A column that keeps the win. */
    fun hint(): Int? = if (solved) null
        else board.availableColumns.firstOrNull { ForcedWin.keepsWin(board, it, movesLeft) }

    companion object {
        fun start(puzzle: DailyPuzzle) = ChallengeRound(puzzle, puzzle.board(), puzzle.winIn)
    }
}

/** What one player has done with the daily challenge. Kept on the phone only. */
data class ChallengeProgress(
    val day: LocalDate? = null,
    val misses: Int = 0,
    val hints: Int = 0,
    val solvedDays: Set<LocalDate> = emptySet(),
    /** Missed days that were saved with a streak repair. */
    val repairedDays: Set<LocalDate> = emptySet(),
    /** Days on which another daily puzzle was solved. */
    val otherDays: Set<LocalDate> = emptySet()
) {
    /** Days that keep the games streak alive. */
    val activeDays: Set<LocalDate> get() = solvedDays + repairedDays + otherDays

    /** Counts start again each day. */
    fun on(today: LocalDate): ChallengeProgress = if (day == today) this else copy(day = today, misses = 0, hints = 0)

    fun solvedOn(date: LocalDate): Boolean = date in solvedDays
    fun missed(today: LocalDate) = on(today).let { it.copy(misses = it.misses + 1) }
    fun hinted(today: LocalDate) = on(today).let { it.copy(hints = it.hints + 1) }
    fun solved(today: LocalDate) = on(today).copy(solvedDays = solvedDays.recent(today) + today)
    fun repaired(date: LocalDate) = copy(repairedDays = repairedDays.recent(date) + date)

    fun alsoPlayed(date: LocalDate) = copy(otherDays = otherDays.recent(date) + date)

    fun encode(): String = JSONObject()
        .put("day", day?.toString().orEmpty()).put("misses", misses).put("hints", hints)
        .put("solved", JSONArray(solvedDays.sorted().map(LocalDate::toString)))
        .put("repaired", JSONArray(repairedDays.sorted().map(LocalDate::toString)))
        .put("other", JSONArray(otherDays.sorted().map(LocalDate::toString)))
        .toString()

    companion object {
        private const val KEEP_DAYS = 800L

        private fun Set<LocalDate>.recent(today: LocalDate) = filterTo(mutableSetOf()) { it > today.minusDays(KEEP_DAYS) }

        fun decode(text: String?): ChallengeProgress {
            if (text == null) return ChallengeProgress()
            return try {
                val json = JSONObject(text)
                ChallengeProgress(
                    day = json.getString("day").takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                    misses = json.getInt("misses"), hints = json.getInt("hints"),
                    solvedDays = json.getJSONArray("solved").dates(), repairedDays = json.getJSONArray("repaired").dates(),
                    otherDays = json.optJSONArray("other")?.dates().orEmpty()
                )
            } catch (_: JSONException) {
                ChallengeProgress()
            } catch (_: java.time.DateTimeException) {
                ChallengeProgress()
            }
        }

        private fun JSONArray.dates() = (0 until length()).mapTo(mutableSetOf()) { LocalDate.parse(getString(it)) }
    }
}

/** One missed day can be saved, at most once a week, so a long streak survives a busy day. */
object StreakRepair {
    private const val MIN_STREAK = 2
    private const val COOLDOWN_DAYS = 7L

    /** The day that would be repaired, or null when there is nothing to save. */
    fun missedDay(activeDays: Set<LocalDate>, repairedDays: Set<LocalDate>, today: LocalDate): LocalDate? {
        val missed = today.minusDays(1)
        if (missed in activeDays) return null
        if ((1L..MIN_STREAK).any { missed.minusDays(it) !in activeDays }) return null
        if (repairedDays.any { ChronoUnit.DAYS.between(it, today) in 0..COOLDOWN_DAYS }) return null
        return missed
    }
}

/** Today's puzzle and what this player has done with it. */
interface DailyChallengeSource {
    val progress: kotlinx.coroutines.flow.Flow<ChallengeProgress>
    suspend fun puzzle(date: LocalDate): DailyPuzzle
    suspend fun update(change: (ChallengeProgress) -> ChallengeProgress)
}
