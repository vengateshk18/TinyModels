package com.ai.tinymodels.domain.daily

import com.ai.tinymodels.domain.games.chess.ChessEngine
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.ChessMove
import com.ai.tinymodels.domain.games.chess.ChessResult
import java.io.File
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Not a test: writes the daily chess puzzles, app/src/main/assets/daily/chess.txt. The calculator plays against
 * itself with some mistakes, and every position with exactly one move that forces mate is kept.
 *
 * TINY_CHESS_PUZZLES=$PWD/app/src/main/assets/daily/chess.txt ./gradlew :app:testDebugUnitTest --tests '*MakeChessPuzzles' --rerun
 */
class MakeChessPuzzles {
    private val easy = Collections.synchronizedSet(linkedSetOf<String>())
    private val hard = Collections.synchronizedSet(linkedSetOf<String>())
    private fun done() = easy.size >= EASY && hard.size >= HARD

    @Test fun write() {
        val out = System.getenv("TINY_CHESS_PUZZLES")
        assumeTrue(out != null)
        val threads = (Runtime.getRuntime().availableProcessors() - 2).coerceAtLeast(1)
        val pool = Executors.newFixedThreadPool(threads)
        repeat(threads) { thread -> pool.execute { val random = Random(20261229 + thread); while (!done()) playOne(random) } }
        pool.shutdown()
        check(pool.awaitTermination(20, TimeUnit.MINUTES))
        File(out).writeText((easy.take(EASY).map { "$it 2" } + hard.take(HARD).map { "$it 3" }).joinToString("\n", postfix = "\n"))
    }

    private fun playOne(random: Random) {
        var game = ChessGame.start(true)
        var gotEasy = false; var gotHard = false
        repeat(130) { ply ->
            if (game.result != ChessResult.IN_PROGRESS || done()) return
            val rated = ChessEngine(depth = 2, budget = 6_000).rate(game.position)
            if (ply > 14 && rated.first().score > 250 && abs(game.lead(true)) <= 11 && (0..63).count { game.position[it] != null } >= 11) {
                val position = game.position
                try {
                    val search = MateSearch(budget = 900_000)
                    val moves = search.movesToMate(position, if (gotHard || hard.size >= HARD) 2 else 3)
                    if (moves != null && moves > 1 && position.legalMoves().count { MateSearch(900_000).mates(position.play(it), moves) } == 1) {
                        // A phone checks one move at a time; none of them may take long.
                        val slowest = position.legalMoves().maxOf { move -> MateSearch().also { it.mates(position.play(move), moves) }.visited }
                        if (slowest < 150_000) {
                            if (moves == 2 && !gotEasy && easy.size < EASY) { easy += position.fen(); gotEasy = true }
                            if (moves == 3 && !gotHard && hard.size < HARD) { hard += position.fen(); gotHard = true }
                        }
                    }
                } catch (_: MateSearch.Spent) {
                    // Too much to look through; the next position may be quicker.
                }
            }
            val pick = if (random.nextFloat() < .72f) rated.first() else rated[random.nextInt(minOf(6, rated.size))]
            game = game.play(ChessMove.unpack(pick.move)) ?: return
        }
    }

    private companion object {
        const val EASY = 208
        const val HARD = 156
    }
}
