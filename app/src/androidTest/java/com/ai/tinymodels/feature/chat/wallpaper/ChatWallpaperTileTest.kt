package com.ai.tinymodels.feature.chat.wallpaper

import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.domain.model.ChatWallpaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatWallpaperTileTest {
    @Test
    fun plainAndMissingResourcesFallBackToTheExistingBackground() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        assertNull(ChatWallpaper.PLAIN.tileRes)
        assertNull(decodeChatWallpaperTile(resources, null))
        assertNull(decodeChatWallpaperTile(resources, 0))
    }

    @Test
    fun orbitsDecodesAtItsOriginalSizeRegardlessOfDisplayDensity() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val tile = requireNotNull(decodeChatWallpaperTile(resources, ChatWallpaper.ORBITS.tileRes))
        assertEquals(384, tile.width)
        assertEquals(384, tile.height)
    }
}
