package com.ai.tinymodels.feature.games

import java.io.File
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.NoGameModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameHubPolicyTest {
    @Test fun gameHubOffersDedicatedActivityNavigation() {
        val source = File("src/main/java/com/ai/tinymodels/feature/games/GamesScreen.kt").readText()
        assertTrue("Games must expose the record shortcuts", "onOpenActivity" in source)
        val routes = File("src/main/java/com/ai/tinymodels/feature/navigation/Routes.kt").readText()
        assertTrue("Activity must be a pushed destination", "GAME_ACTIVITY" in routes)
    }

    @Test fun adaptiveWidthsAndTextScale() {
        assertEquals(1, GameHubLayout.columns(320f, 1.5f))
        assertEquals(2, GameHubLayout.columns(390f, 1f))
        assertEquals(3, GameHubLayout.columns(620f, 1f))
        assertEquals(4, GameHubLayout.columns(1000f, 1f))
        assertFalse(GameHubLayout.splitHeader(390f, 1f))
        assertTrue(GameHubLayout.splitHeader(760f, 1f))
        assertFalse(GameHubLayout.splitHeader(760f, 2f))
    }

    @Test fun historyFiltersUseExactOutcomesAndPreserveOrder() {
        fun match(id: String, kind: GameKind, outcome: GameOutcome) =
            GameRecord(id, kind, NoGameModel, outcome, 0L, 1L)
        val games = listOf(match("same", GameKind.CHESS, GameOutcome.IN_PROGRESS),
            match("same", GameKind.XO, GameOutcome.WIN),
            match("other", GameKind.WORDS, GameOutcome.DRAW),
            match("loss", GameKind.RIDDLES, GameOutcome.LOSS))
        assertEquals(games, GameHistoryFilter.ALL.select(games))
        assertEquals(listOf(games.first()), GameHistoryFilter.IN_PROGRESS.select(games))
        assertEquals(games.drop(1), GameHistoryFilter.FINISHED.select(games))
        assertNotEquals(games[0].historyKey(), games[1].historyKey())
    }

    @Test fun activityTabFallsBackToStats() {
        assertEquals(GameActivityTab.STATS, GameActivityTab.fromRoute(null))
        assertEquals(GameActivityTab.HISTORY, GameActivityTab.fromRoute("history"))
        assertEquals(GameActivityTab.STATS, GameActivityTab.fromRoute("wrong"))
        assertFalse(com.ai.tinymodels.feature.navigation.TabNavigator.showsBottomBar(
            com.ai.tinymodels.feature.navigation.Routes.GAME_ACTIVITY))
    }
}
