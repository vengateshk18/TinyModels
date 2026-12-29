package com.ai.tinymodels.feature.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameLayoutSpecTest {
    private val delta = .01f

    @Test fun `a portrait phone stacks the board above the controls`() {
        assertEquals(GamePaneMode.STACKED, GameLayoutSpec.mode(width = 360f, height = 640f))
    }

    @Test fun `a landscape phone splits into a board pane and a controls pane`() {
        assertEquals(GamePaneMode.TWO_PANE, GameLayoutSpec.mode(width = 752f, height = 268f))
        assertEquals(GamePaneMode.TWO_PANE, GameLayoutSpec.mode(width = 592f, height = 250f))
    }

    @Test fun `a landscape tablet or open foldable uses two panes`() {
        assertEquals(GamePaneMode.TWO_PANE, GameLayoutSpec.mode(width = 1280f, height = 720f))
        assertEquals(GamePaneMode.TWO_PANE, GameLayoutSpec.mode(width = 900f, height = 780f))
    }

    @Test fun `tall or narrow windows stay stacked`() {
        assertEquals(GamePaneMode.STACKED, GameLayoutSpec.mode(width = 800f, height = 1200f))
        assertEquals(GamePaneMode.STACKED, GameLayoutSpec.mode(width = 500f, height = 300f))
        assertEquals(GamePaneMode.STACKED, GameLayoutSpec.mode(width = 600f, height = 600f))
    }

    @Test fun `a sliver of a window is too short for a side by side board`() {
        assertEquals(GamePaneMode.STACKED, GameLayoutSpec.mode(width = 800f, height = 140f))
    }

    @Test fun `the board viewport leaves room for the panes' vertical padding`() {
        assertEquals(248f, GameLayoutSpec.boardViewport(268f), delta)
        assertEquals(0f, GameLayoutSpec.boardViewport(10f), delta)
    }

    @Test fun `a square board in a landscape pane is as tall as the pane`() {
        assertEquals(248f, GameLayoutSpec.boardWidth(248f, BoardShape.Square, maxWidth = 480f), delta)
    }

    @Test fun `a board never grows past its cap on a large tablet`() {
        assertEquals(480f, GameLayoutSpec.boardWidth(700f, BoardShape.Square, maxWidth = 480f), delta)
    }

    @Test fun `a stacked board fills up to its cap`() {
        assertEquals(520f, GameLayoutSpec.boardWidth(null, BoardShape.Square, maxWidth = 520f), delta)
    }

    @Test fun `a board keeps a playable minimum when the pane is very short`() {
        assertEquals(GameLayoutSpec.MIN_BOARD_WIDTH, GameLayoutSpec.boardWidth(20f, BoardShape.Square, maxWidth = 480f), delta)
        assertEquals(60f, GameLayoutSpec.boardWidth(20f, BoardShape.Square, maxWidth = 60f), delta)
    }

    @Test fun `a wide board such as Connect Four is wider than tall`() {
        val shape = BoardShape.Ratio(7f / 6.2f)
        assertEquals(248f * 7f / 6.2f, GameLayoutSpec.boardWidth(248f, shape, maxWidth = 520f), delta)
    }

    @Test fun `a tile grid fits its rows and gaps exactly into the height`() {
        val words = BoardShape.TileGrid(columns = 5, rows = 6, gap = 6f)
        // Six 36dp rows plus five 6dp gaps make 246dp; five 36dp tiles plus four gaps make 204dp.
        assertEquals(204f, words.widthForHeight(246f), delta)
        assertEquals(36f, words.tileForWidth(204f), delta)
        assertEquals(0f, words.widthForHeight(10f) - 4 * 6f, delta)
    }

    @Test fun `Words keys shrink only when a landscape pane is short`() {
        assertEquals(48f, GameLayoutSpec.keyHeight(paneHeight = null), delta)
        assertEquals(48f, GameLayoutSpec.keyHeight(paneHeight = 700f), delta)
        assertEquals(40f, GameLayoutSpec.keyHeight(paneHeight = 268f), delta)
    }

    @Test fun `letters keep their portrait size but never outgrow a small tile`() {
        assertEquals(24f, GameLayoutSpec.letterSize(tile = 59f, fontScale = 1f), delta)
        assertEquals(31.2f, GameLayoutSpec.letterSize(tile = 70f, fontScale = 1.3f), delta)
        assertEquals(15.6f, GameLayoutSpec.letterSize(tile = 30f, fontScale = 1.3f), delta)
    }

    @Test fun `the Start bar is compact only in short windows`() {
        assertTrue(GameLayoutSpec.compactStartBar(height = 300f))
        assertFalse(GameLayoutSpec.compactStartBar(height = 700f))
    }

    @Test fun `a hint shares its line only while the words fit`() {
        assertTrue(GameLayoutSpec.buttonsShareLine(1f))
        assertFalse(GameLayoutSpec.buttonsShareLine(1.3f))
        for (screen in listOf("Riddles", "TwentyQuestions")) assertTrue(screen, "ButtonPair(" in java.io.File("src/main/java/com/ai/tinymodels/feature/games/${screen}Screen.kt").readText())
    }
}
