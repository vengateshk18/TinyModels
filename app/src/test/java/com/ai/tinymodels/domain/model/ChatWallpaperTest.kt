package com.ai.tinymodels.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatWallpaperTest {
    @Test
    fun knownIdsRoundTripAndUnknownIdsUsePlain() {
        assertEquals(ChatWallpaper.ORBITS, ChatWallpaper.fromId("orbits"))
        assertEquals(ChatWallpaper.PLAIN, ChatWallpaper.fromId("future-wallpaper"))
        assertEquals(ChatWallpaper.PLAIN, ChatWallpaper.fromId(null))
        assertEquals(ChatWallpaper.PLAIN, ChatWallpaper.fromId(""))
        assertEquals(ChatWallpaper.PLAIN, ChatWallpaper.fromId("  "))
        assertEquals(
            listOf("plain", "orbits", "botany", "circuits", "notebook", "paws", "waves", "pixels", "trails",
                "galaxy", "snow", "origami"),
            ChatWallpaper.entries.map { it.id }
        )
        ChatWallpaper.entries.forEach { assertEquals(it, ChatWallpaper.fromId(it.id)) }
    }

    @Test
    fun onlyTheNewBackgroundsHaveAWash() {
        assertEquals(
            listOf(ChatWallpaper.GALAXY, ChatWallpaper.SNOW, ChatWallpaper.ORIGAMI),
            ChatWallpaper.entries.filter { it.special }
        )
    }

    @Test
    fun onlyThreeBackgroundsAreFree() {
        assertEquals(listOf(ChatWallpaper.PLAIN, ChatWallpaper.ORBITS, ChatWallpaper.BOTANY), ChatWallpaper.entries.filter { it.free })
    }

    @Test
    fun appSettingsDefaultToPlain() {
        assertEquals(ChatWallpaper.PLAIN, AppSettings().chatWallpaper)
    }
}
