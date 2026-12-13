package com.ai.tinymodels.feature.games

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class GameLandscapeContractTest {
    private fun source(file: String): String = File(
        "src/main/java/com/ai/tinymodels/feature/games/$file.kt"
    ).readText()

    @Test fun everyMatchUsesTheSharedAdaptiveLayout() {
        for (file in listOf("XoScreen", "ConnectFourScreen", "WordsScreen", "RiddlesScreen",
            "TwentyQuestionsScreen", "PaperQuizScreen")) {
            assertTrue("$file should use the two-pane match layout", "AdaptiveGamePanes(" in source(file))
        }
    }

    @Test fun eachGridIsBoundedByAvailableHeight() {
        for (file in listOf("XoScreen", "ConnectFourScreen", "WordsScreen")) {
            assertTrue("$file should constrain the board by height", "GameBoardFrame(" in source(file))
        }
    }

    @Test fun setupSharesAdaptivePanesWhileKeepingStartOutsideTheScrollArea() {
        val setup = source("GameSetupKit")
        val panes = setup.indexOf("AdaptiveGamePanes(")
        assertTrue("setup should reflow, keeping Start pinned", panes >= 0 &&
            setup.indexOf("StartBar(enabled", panes) > panes)
    }
}
