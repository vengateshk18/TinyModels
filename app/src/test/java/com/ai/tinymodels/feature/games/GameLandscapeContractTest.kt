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

    @Test fun panesDecideTheirModeFromTheSharedSpecAndMakeRoomForTheKeyboard() {
        val kit = source("GameUiKit")
        assertTrue("panes should use GameLayoutSpec.mode", "GameLayoutSpec.mode(" in kit)
        assertTrue("boards should be sized by GameLayoutSpec.boardWidth", "GameLayoutSpec.boardWidth(" in kit)
        assertTrue("scrolling panes should pad for the IME", ".imePadding()" in kit)
    }

    @Test fun topBarsAndContentRespectCutoutsInLandscape() {
        for (file in listOf("GameUiKit", "XoScreen")) {
            val text = source(file)
            assertTrue("$file top bar should avoid a side cutout", "windowInsets = gameTopBarInsets()" in text)
            assertTrue("$file should consume the scaffold insets it applied", "consumeWindowInsets(padding)" in text)
        }
    }

    @Test fun wordsSizesBoardKeysAndLettersFromTheSpec() {
        val words = source("WordsScreen")
        assertTrue("Words board should fit its tile grid to the height", "BoardShape.TileGrid(" in words)
        assertTrue("Words keys should shrink in short panes", "GameLayoutSpec.keyHeight(" in words)
        assertTrue("Words letters should fit small tiles", "GameLayoutSpec.letterSize(" in words)
    }

    @Test fun setupStartBarIsCompactInShortWindows() {
        assertTrue("GameLayoutSpec.compactStartBar(" in source("GameSetupKit"))
    }

    @Test fun twentyQuestionsKeepsTheNewestTurnInView() {
        assertTrue("primaryFollow =" in source("TwentyQuestionsScreen"))
    }

    @Test fun gamesHistoryDeleteDialogSurvivesRotation() {
        assertTrue("rememberSaveable { mutableStateOf<String?>(null) }" in source("GamesScreen"))
    }

    @Test fun everyGameHasTinyAndShowsItsResultInADialog() {
        for (file in listOf("ChessScreen", "XoScreen", "ConnectFourScreen", "WordsScreen", "RiddlesScreen", "TwentyQuestionsScreen", "PaperQuizScreen")) {
            assertTrue("$file: Tiny", "GameStage(" in source(file))
            assertTrue("$file: result", "GameResult(" in source(file))
        }
        assertTrue("side by side in a low window", "maxWidth > maxHeight" in source("GameResult"))
    }
}
