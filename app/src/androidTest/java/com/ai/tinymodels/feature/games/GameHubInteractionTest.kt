package com.ai.tinymodels.feature.games

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.GameStats
import com.ai.tinymodels.domain.games.NoGameModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class GameHubInteractionTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun recordShortcutsOpenTheRequestedTabInCompactAndWideLayouts() {
        val width = mutableStateOf(340.dp)
        val selected = mutableStateOf<GameActivityTab?>(null)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(width.value, 300.dp)) {
                    RecordSummary(GamesState(history = emptyList(), stats = GameStats(dayStreak = 1)),
                        { selected.value = it })
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.games_stats_tab)).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(GameActivityTab.STATS, selected.value)
            width.value = 500.dp
        }
        compose.onNodeWithText(context.getString(R.string.games_history_tab)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(GameActivityTab.HISTORY, selected.value) }
    }

    @Test fun historyFiltersAndResumeUseSavedKindAndId() {
        val ongoing = GameRecord("same", GameKind.WORDS, NoGameModel, GameOutcome.IN_PROGRESS, 1, 2)
        val finished = GameRecord("same", GameKind.CHESS, NoGameModel, GameOutcome.WIN, 1, 3)
        val filter = mutableStateOf(GameHistoryFilter.ALL)
        val opened = mutableStateOf<GameRecord?>(null)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(380.dp, 640.dp)) {
                    GameHistoryContent(GamesState(history = listOf(finished, ongoing)), filter.value,
                        { filter.value = it }, { opened.value = it }, {}, {})
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.common_resume)).performClick()
        compose.runOnIdle { assertEquals(ongoing, opened.value) }
        compose.onNode(hasText(context.getString(R.string.games_filter_finished)) and hasClickAction()).performClick()
        compose.onNodeWithText(context.getString(R.string.words_name)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.chess_name)).assertIsDisplayed()
    }
}
