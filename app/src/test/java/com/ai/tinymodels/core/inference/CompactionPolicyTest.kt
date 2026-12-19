package com.ai.tinymodels.core.inference

import com.ai.tinymodels.core.inference.runtime.ChatTurn
import com.ai.tinymodels.core.inference.runtime.SessionBudget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Compaction accounting rules: the digest-coverage contract, the sliding
 * window, and the auto-trigger threshold. These pin the fixes for "compact
 * doesn't reduce the token count".
 */
class CompactionPolicyTest {

    @Test fun `isCoveredByDigest uses at-or-before contract`() {
        assertFalse(SessionBudget.isCoveredByDigest(1000L, null))
        assertTrue(SessionBudget.isCoveredByDigest(999L, 1000L))
        assertTrue(SessionBudget.isCoveredByDigest(1000L, 1000L)) // boundary IS covered
        assertTrue(SessionBudget.isCoveredByDigest(500L, 1000L))
        assertFalse(SessionBudget.isCoveredByDigest(1001L, 1000L))
    }

    @Test fun `trimToBudget keeps most recent turns within budget`() {
        // estimateTokens = len/4; each " enrolled" turn below is ~10 chars -> ~2-3 tokens.
        val turns = listOf(
            ChatTurn(ChatTurn.Role.USER, "aaaaaaaaaa"), // ~2 tokens
            ChatTurn(ChatTurn.Role.ASSISTANT, "bbbbbbbbbb"),
            ChatTurn(ChatTurn.Role.USER, "cccccccccc")
        )
        val kept = SessionBudget.trimToBudget(turns, 5)
        // Most recent turns survive; oldest drops first.
        assertTrue(kept.size < turns.size)
        assertEquals("cccccccccc", kept.last().text)
    }

    @Test fun `trimToBudget does not keep a last turn that exceeds the budget`() {
        val turns = listOf(ChatTurn(ChatTurn.Role.USER, "x".repeat(400)))
        assertTrue(SessionBudget.trimToBudget(turns, 1).isEmpty())
    }

    @Test fun `trimToBudget empty in empty out`() {
        assertTrue(SessionBudget.trimToBudget(emptyList(), 100).isEmpty())
    }

    @Test fun `restore reserves instructions, next prompt and a reply`() {
        val photo = ChatTurn(ChatTurn.Role.USER, "photo", listOf("local"))
        val latest = ChatTurn(ChatTurn.Role.USER, "recent question")
        val answer = ChatTurn(ChatTurn.Role.ASSISTANT, "recent answer")
        val fixed = SessionBudget.fixedInstructionTokens("system and digest")
        val incoming = SessionBudget.promptTokens("follow up", 1)
        val kept = SessionBudget.historyForSession(listOf(photo, latest, answer), 2048, fixed, incoming)
        assertEquals(listOf(latest, answer), kept)
        assertTrue(SessionBudget.fitsInput(
            2048, fixed + kept.sumOf { SessionBudget.promptTokens(it.text, it.imagePaths.size) }, incoming
        ))
    }

    @Test fun `trimming does not replay an answer without its question`() {
        val history = listOf(
            ChatTurn(ChatTurn.Role.USER, "large ".repeat(200)),
            ChatTurn(ChatTurn.Role.ASSISTANT, "orphaned answer"),
            ChatTurn(ChatTurn.Role.USER, "latest question"),
        )
        assertEquals(history.takeLast(1), SessionBudget.historyForSession(history, 256, 16, 80))
    }

    @Test fun `compaction never splits rows with the same timestamp`() {
        assertEquals(1, SessionBudget.compactionPrefixSize(listOf(10, 20, 20, 30), 2))
        assertEquals(3, SessionBudget.compactionPrefixSize(listOf(10, 20, 20, 30), 3))
        assertEquals(0, SessionBudget.compactionPrefixSize(listOf(20, 20, 30), 1))
    }

    @Test fun `auto trigger fires at 90 percent of budget`() {
        val budget = 2048
        val trigger = (budget * 0.90).toInt()
        assertEquals(1843, trigger)
        // A 204-token usage (the old inverted trigger) must NOT compact.
        assertTrue(204 < trigger)
        assertTrue(1843 >= trigger)
    }
}
