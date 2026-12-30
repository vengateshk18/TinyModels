package com.ai.tinymodels.feature.devnotes

import com.ai.tinymodels.BuildConfig
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevNotesTest {
    private val notes by lazy { parseDevNotes(File("src/main/assets/dev_notes.json").readText()) }

    @Test fun `every release on GitHub is listed with the newest first`() = assertEquals(
        listOf("1.2.1", "1.2.0", "1.1.1", "1.1.0", "1.0.6", "1.0.2", "1.0.0"), notes.filter { it.released }.map { it.version }.takeLast(7)
    )

    @Test fun `the version being built always has notes`() =
        assertTrue("Write the notes for ${BuildConfig.VERSION_NAME}", notes.any { it.version == BuildConfig.VERSION_NAME.removeSuffix("-debug") })

    @Test fun `each note says when and what`() = notes.forEach { note ->
        assertTrue(note.version, note.title.isNotBlank() && note.added.isNotEmpty())
        assertTrue(note.version, (note.added + note.improved).all { it.text.isNotBlank() })
        if (note.released) LocalDate.parse(note.date)
    }

    @Test fun `released notes link to their GitHub page`() {
        assertEquals("https://github.com/vengateshk18/TinyModels/releases/tag/v1.1.0", notes.first { it.version == "1.1.0" }.url)
        assertEquals("https://github.com/vengateshk18/TinyModels/releases/tag/1.2.1", notes.first { it.version == "1.2.1" }.url)
        assertNull(notes.first { !it.released }.url)
    }

    @Test fun `the coming update shows only in test builds`() {
        assertEquals(1, notes.shownIn(debug = true).count { !it.released })
        assertEquals(notes.filter { it.released }, notes.shownIn(debug = false))
    }
}
