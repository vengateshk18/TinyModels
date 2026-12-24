package com.ai.tinymodels.domain.voice

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogTest {
    private fun phone(name: String, tag: String, network: Boolean = false, installed: Boolean = true, quality: Int = 300) =
        PhoneVoice(name, Locale.forLanguageTag(tag), quality, network, installed)

    private val voices = listOf(
        phone("en-us-x-iom-local", "en-US"), phone("en-us-x-sfg-local", "en-US"), phone("en-us-x-sfg-network", "en-US", network = true),
        phone("en-gb-x-gba-local", "en-GB"), phone("en-in-x-end-local", "en-IN", installed = false),
        phone("ta-in-x-tac-local", "ta-IN"), phone("ta-in-x-tad-local", "ta-IN"),
        phone("com.maker.voice#male_2-local", "en-US"), phone("mystery", "en-US")
    )

    @Test
    fun `phone voices are sorted into women and men and numbered`() {
        val found = VoiceCatalog.phone(voices, Locale.US)
        assertEquals(listOf("en-us-x-sfg-local", "en-gb-x-gba-local"), found.filter { it.gender == VoiceGender.WOMAN }.map { it.phoneName })
        assertEquals(listOf(1, 2), found.filter { it.gender == VoiceGender.WOMAN }.map { it.number })
        assertEquals(setOf("en-us-x-iom-local", "com.maker.voice#male_2-local"),
            found.filter { it.gender == VoiceGender.MAN }.map { it.phoneName }.toSet())
        assertEquals(listOf("mystery"), found.filter { it.gender == VoiceGender.UNKNOWN }.map { it.phoneName })
        assertEquals(listOf(VoiceGender.WOMAN, VoiceGender.MAN), VoiceCatalog.phone(voices, Locale.forLanguageTag("ta-IN")).map { it.gender })
    }

    @Test
    fun `voices that need the internet or are not installed are left out`() {
        val names = VoiceCatalog.phone(voices, Locale.US).map { it.phoneName }
        assertTrue("en-us-x-sfg-network" !in names && "en-in-x-end-local" !in names)
    }

    @Test
    fun `there are five natural women and five natural men`() {
        assertEquals(listOf("natural:F1", "natural:F5", "natural:M1", "natural:M5"),
            VoiceCatalog.natural.map { it.id }.let { listOf(it[0], it[4], it[5], it[9]) })
        assertEquals(listOf(0, 4, 5, 9), listOf("natural:F1", "natural:F5", "natural:M1", "natural:M5").map { VoiceCatalog.speaker(it) })
        assertNull(VoiceCatalog.speaker("natural:F9"))
        assertNull(VoiceCatalog.speaker("phone:mystery"))
    }

    @Test
    fun `a natural voice is used only when it is downloaded and speaks the language`() {
        val german = Locale.GERMAN
        assertEquals(NaturalVoice(6, "de"), VoiceCatalog.naturalFor("natural:M2", german, ready = true))
        assertNull(VoiceCatalog.naturalFor("natural:M2", german, ready = false))
        assertNull(VoiceCatalog.naturalFor("natural:M2", Locale.forLanguageTag("ta"), ready = true))
        assertNull(VoiceCatalog.naturalFor("", german, ready = true))
    }

    @Test
    fun `when the chosen voice cannot speak the language one of the same gender does`() {
        val tamil = Locale.forLanguageTag("ta-IN")
        assertEquals("ta-in-x-tad-local", VoiceCatalog.phoneFor("natural:M2", voices, tamil)?.phoneName)
        assertEquals("ta-in-x-tad-local", VoiceCatalog.phoneFor("phone:en-us-x-iom-local", voices, tamil)?.phoneName)
        assertEquals("en-us-x-iom-local", VoiceCatalog.phoneFor("phone:en-us-x-iom-local", voices, Locale.US)?.phoneName)
        // Automatic leaves the choice to the phone.
        assertNull(VoiceCatalog.phoneFor("", voices, Locale.US))
        assertNull(VoiceCatalog.phoneFor("phone:gone", voices, Locale.US))
    }
}
