package com.ai.tinymodels.feature.games

import com.ai.tinymodels.domain.games.XoResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstGameMotionTest {
    private val board = FirstGameMotion.board

    @Test fun `the reply and the winning mark draw in order before celebrating`() {
        assertEquals(XoResult.HUMAN_WIN, board.result)
        val moves = board.moves.map { it.digitToInt() }
        val (reply, winner) = moves.takeLast(2)
        assertEquals(0f, FirstGameMotion.ink(reply, 0f))
        var drewReply = false
        var drewWinner = false
        for (time in 0..FirstGameMotion.durationMs step 16) {
            val t = time.toFloat()
            moves.dropLast(2).forEach { assertEquals(1f, FirstGameMotion.ink(it, t)) }
            val o = FirstGameMotion.ink(reply, t)
            val x = FirstGameMotion.ink(winner, t)
            if (o > 0f && o < 1f) drewReply = true
            if (x > 0f && x < 1f) drewWinner = true
            if (x > 0f) assertEquals(1f, o)
            if (x < 1f) assertEquals(0f, FirstGameMotion.highlight(board.winningLine.first(), t))
        }
        assertTrue(drewReply && drewWinner)
        assertEquals(1f, FirstGameMotion.ink(winner, FirstGameMotion.durationMs.toFloat()))
    }

    @Test fun `only the winning line lights up in sequence and stays lit at rest`() {
        val (first, middle, last) = board.winningLine
        val litOrder = board.winningLine.map { cell ->
            (0..FirstGameMotion.durationMs).first { FirstGameMotion.highlight(cell, it.toFloat()) > 0f }
        }
        assertTrue(litOrder.zipWithNext().all { (left, right) -> left < right })
        for (cell in board.cells.indices) {
            val expected = if (cell in listOf(first, middle, last)) 1f else 0f
            assertEquals(expected, FirstGameMotion.highlight(cell, FirstGameMotion.durationMs.toFloat()))
            assertEquals(expected, FirstGameMotion.highlight(cell, Float.MAX_VALUE))
        }
    }
}
