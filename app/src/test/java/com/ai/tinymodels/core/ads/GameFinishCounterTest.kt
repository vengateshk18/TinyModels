package com.ai.tinymodels.core.ads

import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameFinishCounterTest {
    @Test fun upgradeRemovesOnlyLegacyResultKeysAndKeepsCadence() {
        val prefs = mutableMapOf<String, Any>(
            "launched" to true, "finished" to 5, "last_shown_at" to 42L, "last_shown_ordinal" to 3,
            "game:old" to 1, "game:newer" to 5
        )
        val counter = counter(prefs)
        assertEquals(setOf("launched", "finished", "last_shown_at", "last_shown_ordinal"), prefs.keys)
        assertEquals(0, counter.ordinalFor("newer"))
        counter.recordFinished("next")
        assertEquals(6, counter.ordinalFor("next"))
        assertEquals(42L, prefs["last_shown_at"])
        assertEquals(3, prefs["last_shown_ordinal"])
    }

    @Test fun historyRotationAndProcessRestartCannotAdvanceOrReviveResults() {
        val prefs = mutableMapOf<String, Any>()
        val counter = counter(prefs)
        assertEquals(0, counter.ordinalFor(null))
        assertEquals(0, counter.ordinalFor("history"))
        counter.recordFinished("a")
        counter.recordFinished("b")
        counter.recordFinished("c")
        counter.recordFinished("c")
        repeat(10) { assertEquals(3, counter.ordinalFor("c")) }
        assertEquals(0, counter.ordinalFor("a"))
        assertEquals(3, prefs["finished"])
        val restarted = counter(prefs)
        assertEquals(0, restarted.ordinalFor("c"))
        restarted.recordFinished("d")
        assertEquals(4, restarted.ordinalFor("d"))
        assertEquals(0, restarted.ordinalFor("c"))
    }

    @Test fun thousandsOfCompletionsUseConstantSpaceAndOnlyTheLatestIsEligible() {
        val prefs = mutableMapOf<String, Any>()
        val counter = counter(prefs)
        repeat(3_000) { counter.recordFinished("match-$it") }
        assertEquals(3_000, prefs["finished"])
        assertEquals(1, prefs.size)
        assertEquals(0, counter.ordinalFor("match-2"))
        val ordinal = counter.ordinalFor("match-2999")
        assertTrue(InterstitialCadence.canShowAfterGame(false, 400_000_000L, ordinal, 2_998, 0L))
        assertFalse(InterstitialCadence.canShowAfterGame(false, 400_000_000L, ordinal, 3_000, 0L))
        counter.recordFinished("next")
        assertEquals(0, counter.ordinalFor("match-2999"))
    }

    @Test fun failedPacingWriteCannotTurnASavedGameIntoAFailedSaveOrMakeItEligible() {
        val counter = counter(mutableMapOf("finished" to 2), failWrites = true)
        counter.recordFinished("third")
        assertEquals(0, counter.ordinalFor("third"))
    }

    private fun counter(data: MutableMap<String, Any>, failWrites: Boolean = false): GameFinishCounter {
        val editor = mockk<SharedPreferences.Editor>()
        every { editor.remove(any()) } answers { data.remove(firstArg<String>()); editor }
        every { editor.putInt(any(), any()) } answers { data[firstArg()] = secondArg<Int>(); editor }
        every { editor.apply() } answers {
            if (failWrites) throw IllegalStateException("Preferences unavailable")
        }
        val prefs = mockk<SharedPreferences>()
        every { prefs.all } answers { data.toMap() }
        every { prefs.edit() } returns editor
        every { prefs.getInt(any(), any()) } answers { data[firstArg<String>()] as? Int ?: secondArg() }
        return GameFinishCounter(prefs)
    }
}
