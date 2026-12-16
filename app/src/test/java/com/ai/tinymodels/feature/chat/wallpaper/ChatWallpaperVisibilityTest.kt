package com.ai.tinymodels.feature.chat.wallpaper

import com.ai.tinymodels.feature.chat.model.ModelChipState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatWallpaperVisibilityTest {
    private val ready = ModelChipState.Ready("small-model", "CPU")
    private val loading = ModelChipState.Loading
    private val error = ModelChipState.Error("Model unavailable")
    private val notSelected = ModelChipState.NotSelected

    @Test fun modelPickerAndNoDownloadsKeepTheOriginalBackdrop() {
        for (hasMessages in listOf(false, true)) {
            for (model in listOf(ready, loading, error, notSelected)) {
                assertFalse(showsChatWallpaper(false, model, hasMessages))
            }
            assertFalse(showsChatWallpaper(true, notSelected, hasMessages))
        }
    }

    @Test fun readyStartersAndVisibleHistoriesReceiveThePattern() {
        assertTrue(showsChatWallpaper(true, ready, false))
        for (model in listOf(ready, loading, error)) {
            assertTrue(showsChatWallpaper(true, model, true))
        }
        assertFalse(showsChatWallpaper(true, loading, false))
        assertFalse(showsChatWallpaper(true, error, false))
    }
}
