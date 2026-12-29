package com.ai.tinymodels.domain.daily

import com.ai.tinymodels.domain.games.chess.ChessPosition
import com.ai.tinymodels.domain.games.chess.ChessResult
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyChessTest {
    /** Two rooks against a bare king: a ladder. */
    private val ladder = ChessPuzzle("7k/8/8/8/8/8/R7/1R4K1 w - - 0 1", 2)
    private fun ChessPuzzleRound.move(uci: String) = play(game.position.move(uci)!!)

    @Test fun `counts the moves to a forced mate`() {
        assertEquals(2, ForcedMate.movesToMate(ChessPosition.fromFen(ladder.fen), 3))
        assertEquals(1, ForcedMate.movesToMate(ChessPosition.fromFen("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1"), 3))
        assertNull(ForcedMate.movesToMate(ChessPosition.START, 2))
        assertNull("Stalemate is not mate", ForcedMate.movesToMate(ChessPosition.fromFen("7k/8/5KQ1/8/8/8/8/8 b - - 0 1"), 1))
    }

    @Test fun `a right move is answered and the next one mates`() {
        val start = ChessPuzzleRound.start(ladder)
        val first = start.move("a2a7") as ChessPuzzleMove.Correct
        assertEquals(1, first.round.movesLeft)
        assertEquals("the defence has replied", 2, first.round.game.moves.size)
        assertFalse(first.round.solved)
        val last = first.round.move("b1b8") as ChessPuzzleMove.Correct
        assertTrue(last.round.solved)
        assertEquals(ChessResult.WHITE_WINS, last.shown.result)
        assertNull("nothing more to play", last.round.hint())
    }

    @Test fun `a move that lets the mate slip is shown and not kept`() {
        val wrong = ChessPuzzleRound.start(ladder).move("a2a3") as ChessPuzzleMove.Wrong
        assertEquals(1, wrong.shown.moves.size)
    }

    @Test fun `a hint keeps the mate`() {
        val round = ChessPuzzleRound.start(ladder)
        assertTrue(round.play(round.hint()!!) is ChessPuzzleMove.Correct)
    }

    @Test fun `Black can be the player too`() {
        val round = ChessPuzzleRound.start(ChessPuzzle("6k1/8/8/8/8/1r6/r7/6K1 b - - 0 1", 1))
        assertFalse(round.game.humanWhite)
        assertTrue((round.move("b3b1") as ChessPuzzleMove.Correct).round.solved)
    }

    private val shipped by lazy { ChessPuzzles.parse(File("src/main/assets/daily/chess.txt").readText()) }

    @Test fun `there is a new puzzle every day for a year, harder at the weekend`() {
        val days = (0L until 364).map { LocalDate.of(2027, 1, 4).plusDays(it) }
        assertEquals(364, days.map(shipped::on).distinct().size)
        days.forEach { assertEquals("$it", if (it.dayOfWeek < DayOfWeek.FRIDAY) 2 else 3, shipped.on(it).mateIn) }
        assertEquals("same for everyone", shipped.on(days[9]), shipped.on(days[9]))
    }

    @Test fun `every shipped puzzle has exactly one first move`() {
        shipped.all.parallelStream().forEach { puzzle ->
            val position = ChessPosition.fromFen(puzzle.fen)
            assertNull(puzzle.fen, ForcedMate.movesToMate(position, puzzle.mateIn - 1))
            assertEquals(puzzle.fen, 1, position.legalMoves().count { ForcedMate.keepsMate(position, it, puzzle.mateIn) })
        }
    }
}
