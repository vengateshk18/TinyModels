package com.ai.tinymodels.domain.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyDirectionsTest {
    @Test
    fun `nothing is added while everything is automatic`() {
        assertNull(ReplyDirections.system("", VoiceTone.NATURAL, speaking = true))
        assertEquals("Hi", ReplyDirections.remind("Hi", ""))
    }

    @Test
    fun `the language is named so that any model understands it`() {
        assertTrue(ReplyDirections.system("ta", VoiceTone.NATURAL, speaking = false)!!.contains("Tamil (தமிழ்)"))
        assertTrue(ReplyDirections.remind("Hi", "ja").contains("Japanese"))
        assertTrue(ReplyDirections.remind("Hi", "ja").startsWith("Hi"))
    }

    @Test
    fun `tone is only for speech`() {
        assertNull(ReplyDirections.system("", VoiceTone.CHEERFUL, speaking = false))
        assertTrue(ReplyDirections.system("", VoiceTone.CHEERFUL, speaking = true)!!.contains("cheerful"))
    }

    @Test
    fun `every offered language has its own name and an English one`() {
        assertEquals(ReplyLanguage.all.size, ReplyLanguage.all.map { it.tag }.distinct().size)
        ReplyLanguage.all.forEach {
            assertTrue(it.tag, it.ownName.isNotBlank() && it.englishName.isNotBlank())
            assertFalse(it.tag, it.englishName.equals(it.tag, true))
        }
        assertTrue(ReplyLanguage.all.map { it.tag }.containsAll(listOf("en", "de", "es", "fr", "hi", "ja", "ru", "ta")))
        assertNull(ReplyLanguage.of("xx"))
        assertNull(ReplyLanguage.of(""))
    }

    @Test
    fun `a chosen language decides what is heard and spoken`() {
        assertEquals("ta", ReplyDirections.speechLocale("ta", java.util.Locale.GERMANY).language)
        assertEquals(java.util.Locale.GERMANY, ReplyDirections.speechLocale("", java.util.Locale.GERMANY))
        // The same language as the phone keeps the phone's accent.
        assertEquals(java.util.Locale.UK, ReplyDirections.speechLocale("en", java.util.Locale.UK))
    }

    @Test
    fun `saved voice preferences survive odd values`() {
        val chosen = VoicePreferences("natural:F2", 1.25f, .9f, VoiceTone.CALM, captions = false, captionSize = CaptionSize.LARGE)
        assertEquals(chosen, VoicePreferences.decode(chosen.encode()))
        assertEquals(VoicePreferences(), VoicePreferences.decode(null))
        assertEquals(VoicePreferences(), VoicePreferences.decode("{oops"))
        assertEquals(VoicePreferences.MAX_RATE, VoicePreferences.decode("""{"speed":99}""").speed)
    }
}
