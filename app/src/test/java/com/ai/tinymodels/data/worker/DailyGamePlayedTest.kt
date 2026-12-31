package com.ai.tinymodels.data.worker

import com.ai.tinymodels.domain.daily.ChallengeProgress
import com.ai.tinymodels.domain.daily.DailyGame
import com.ai.tinymodels.domain.games.DailyWord
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyGamePlayedTest {
    private val today = LocalDate.of(2026, 12, 31)
    private val nothing = ChallengeProgress()
    private fun word(date: LocalDate, outcome: GameOutcome) = GameRecord(DailyWord.id(date), GameKind.WORDS, GameModelFile("", ""), outcome, 0, 0)

    @Test fun `each reminder looks at its own game`() {
        val solved = nothing.solved(today)
        fun left(four: ChallengeProgress, chess: ChallengeProgress, records: List<GameRecord> = emptyList()) =
            DailyGame.entries.filterNot { dailyGamePlayed(it, today, four, chess, records) }
        assertEquals(DailyGame.entries.toList(), left(nothing, nothing))
        assertEquals(listOf(DailyGame.CHESS, DailyGame.WORD), left(solved, nothing))
        assertEquals(listOf(DailyGame.CONNECT_FOUR, DailyGame.WORD), left(nothing, solved))
    }

    @Test fun `a word that is finished needs no reminder, one that is only started does`() {
        fun played(vararg records: GameRecord) = dailyGamePlayed(DailyGame.WORD, today, nothing, nothing, records.toList())
        assertTrue(played(word(today, GameOutcome.LOSS)))
        assertFalse(played(word(today, GameOutcome.IN_PROGRESS)))
        assertFalse(played(word(today.minusDays(1), GameOutcome.WIN)))
    }
}
