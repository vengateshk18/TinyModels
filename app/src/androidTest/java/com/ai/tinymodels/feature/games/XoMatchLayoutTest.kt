package com.ai.tinymodels.feature.games

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoGame
import com.ai.tinymodels.domain.games.XoMark
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class XoMatchLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun matchStatusAndActionsFollowTheCurrentPosition() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val game = XoGame("test", GameModelFile("test", "Opponent.gguf"), XoBoard.restore(XoMark.O, "4"), 0, 0)
        val state = mutableStateOf(XoState(game = game, modelReady = true, work = XoWork.MODEL_TURN))
        compose.setContent {
            MaterialTheme {
                MatchContent(requireNotNull(state.value.game), state.value, {}, {}, {}, {}, {}, {}, {})
            }
        }
        fun shown(id: Int) = compose.onNodeWithText(context.getString(id)).assertExists()
        shown(R.string.xo_thinking)
        shown(R.string.xo_stop)
        compose.runOnIdle { state.value = state.value.copy(work = null, error = XoError.INVALID_MOVE) }
        shown(R.string.xo_invalid_move)
        shown(R.string.xo_backup_move)
        compose.runOnIdle { state.value = state.value.copy(modelReady = false, error = XoError.MISSING_MODEL) }
        shown(R.string.games_browse_models)
        for ((moves, label) in listOf("03142" to R.string.xo_you_win, "031465" to R.string.xo_model_wins,
            "012436587" to R.string.xo_draw)) {
            compose.runOnIdle { state.value = XoState(game = game.copy(board = XoBoard.restore(XoMark.O, moves))) }
            // The result opens in a dialog once the last mark has been seen.
            compose.waitUntil(5_000) { compose.onAllNodesWithText(context.getString(label)).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(compose.onAllNodesWithText(context.getString(R.string.xo_play_again)).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun shortLandscapeKeepsBottomRowInViewAndActionsBesideIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val game = XoGame("test", GameModelFile("test", "Opponent.gguf"), XoBoard.start(XoMark.X), 0, 0)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(560.dp, 230.dp).testTag("viewport")) {
                    MatchContent(game, XoState(game = game, modelReady = true), {}, {}, {}, {}, {}, {}, {})
                }
            }
        }
        val viewport = compose.onNodeWithTag("viewport").getUnclippedBoundsInRoot()
        val cell = compose.onNodeWithContentDescription(
            context.getString(R.string.xo_cell, 9, context.getString(R.string.xo_empty_cell))
        ).getUnclippedBoundsInRoot()
        val action = compose.onNodeWithText(context.getString(R.string.riddles_hint)).getUnclippedBoundsInRoot()
        assertTrue("Ninth cell extends below viewport: $cell, $viewport", cell.bottom <= viewport.bottom)
        assertTrue("The action belongs beside the board: $action, $cell", action.left >= cell.right)
        assertTrue("Cells must remain touchable", cell.bottom - cell.top >= 48.dp)
    }
}
