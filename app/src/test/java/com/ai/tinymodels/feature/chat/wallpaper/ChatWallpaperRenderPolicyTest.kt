package com.ai.tinymodels.feature.chat.wallpaper

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatWallpaperRenderPolicyTest {
    @Test
    fun bundledPatternTilesAreSmallAndHaveTransparency() {
        val names = listOf("orbits", "botany", "circuits", "notebook", "paws", "waves", "pixels", "trails",
            "galaxy", "snow", "origami")
        val directory = File("src/main/res/drawable-nodpi")
        for (name in names) {
            val file = directory.resolve("chat_pattern_$name.png")
            assertTrue("Missing $file", file.isFile)
            assertTrue("$name exceeds 50 KiB", file.length() in 1L..51_200L)
            val image = requireNotNull(ImageIO.read(file)) { "$name is not a valid PNG" }
            assertEquals(name, 384, image.width)
            assertEquals(name, 384, image.height)
            val pixels = image.getRGB(0, 0, 384, 384, null, 0, 384)
            assertTrue("$name needs a clear field", pixels.any { it ushr 24 == 0 })
            assertTrue("$name needs opaque ink", pixels.any { it ushr 24 == 255 })
            assertTrue("$name needs antialiasing", pixels.any { it ushr 24 in 1..254 })
            assertTrue("$name needs white ink", pixels.all { it ushr 24 == 0 || it and 0xffffff == 0xffffff })
        }
    }

    @Test
    fun noTileIsTransparentAndInkOnlyUsesThemeOpacity() {
        assertEquals(0f, wallpaperOpacity(0f, false), 0f)
        assertEquals(0.09f, wallpaperOpacity(0.49f, true), 0f)
        assertEquals(0.06f, wallpaperOpacity(0.5f, true), 0f)
        assertEquals(0.06f, wallpaperOpacity(1f, true), 0f)
    }
}
