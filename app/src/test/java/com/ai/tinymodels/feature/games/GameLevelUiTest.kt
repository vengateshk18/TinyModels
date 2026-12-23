package com.ai.tinymodels.feature.games

import com.ai.tinymodels.R
import com.ai.tinymodels.domain.games.GameLevel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameLevelUiTest {
    private fun source(file: String): String = File(
        "src/main/java/com/ai/tinymodels/feature/games/$file.kt"
    ).readText()

    @Test fun everyLevelHasItsOwnNameAndDescription() {
        assertEquals(GameLevel.entries.size, GameLevel.entries.map(GameLevelCopy::name).toSet().size)
        assertEquals(GameLevel.entries.size, GameLevel.entries.map(GameLevelCopy::description).toSet().size)
        assertEquals(R.string.game_level_hard, GameLevelCopy.name(GameLevel.HARD))
    }

    @Test fun boardGamesLetThePlayerPickAStrengthAndPassItToStart() {
        val xo = source("XoScreen")
        assertTrue("XO setup shows the level picker", "GameLevelPicker(" in xo)
        assertTrue("XO start receives the level", "onStart(side, it, level)" in xo)
        val c4 = source("ConnectFourScreen")
        assertTrue("Connect Four setup shows the level picker", "GameLevelPicker(" in c4)
        assertTrue("Connect Four start receives the level", "viewModel.start(it, humanFirst, level)" in c4)
    }

    @Test fun theModelsReasonIsShownOnBothBoards() {
        assertTrue("ModelSaysCard(state.modelSays)" in source("XoScreen"))
        assertTrue("ModelSaysCard(state.modelSays)" in source("ConnectFourScreen"))
    }
}
