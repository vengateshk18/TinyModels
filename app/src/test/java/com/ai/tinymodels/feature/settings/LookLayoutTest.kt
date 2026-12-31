package com.ai.tinymodels.feature.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meet Tiny, Theme and Chat background use the whole screen, however it is held. */
class LookLayoutTest {
    @Test fun `a phone held upright and a tablet held upright show one column`() {
        assertFalse(sideBySide(360f, 700f))
        assertFalse(sideBySide(800f, 1180f))
        assertFalse("a small split window", sideBySide(420f, 300f))
    }

    @Test fun `a phone on its side and a tablet on its side show two`() {
        assertTrue(sideBySide(640f, 300f))
        assertTrue(sideBySide(800f, 330f))
        assertTrue(sideBySide(1280f, 740f))
    }

    @Test fun `more room means more columns and large text means fewer`() {
        assertEquals(3, lookColumns(328f, 1f, minimumDp = 104f, most = 7))
        assertEquals(7, lookColumns(1200f, 1f, minimumDp = 104f, most = 7))
        assertEquals(6, lookColumns(700f, 1f, minimumDp = 104f, most = 7))
        assertEquals(1, lookColumns(180f, 1.5f, minimumDp = 104f, most = 7))
        assertEquals(2, lookColumns(328f, 1.5f, minimumDp = 104f, most = 7))
        assertEquals(3, lookColumns(200f, 1f, minimumDp = 104f, most = 7, least = 3))
    }

    @Test fun `no screen keeps a fixed width`() {
        for (name in listOf("settings/ChatWallpaperScreen.kt", "settings/AppearanceDetailScreen.kt", "tiny/TinyScreen.kt")) {
            val code = File("src/main/java/com/ai/tinymodels/feature/$name").readText()
            assertTrue(name, "sideBySide(" in code)
            for (width in listOf("520.dp", "640.dp", "680.dp")) assertFalse("$name $width", "widthIn(max = $width)" in code)
        }
    }
}
