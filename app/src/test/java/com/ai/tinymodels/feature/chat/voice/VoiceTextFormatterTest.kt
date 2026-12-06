package com.ai.tinymodels.feature.chat.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTextFormatterTest {

    @Test
    fun `strips common inline and block markdown`() {
        val markdown = """
            ## Heading
            **Bold** and *italic* and ~~strike~~ with `code` and [link](https://example.com).
            - item one
            > quote
        """.trimIndent()

        val plain = VoiceTextFormatter.toPlainText(markdown)

        assertEquals(
            "Heading\nBold and italic and strike with code and link.\nitem one\nquote",
            plain
        )
    }

    @Test
    fun `removes fenced code blocks entirely`() {
        val markdown = """
            Before.

            ```kotlin
            val secret = "do not read this"
            ```

            After.
        """.trimIndent()

        val plain = VoiceTextFormatter.toPlainText(markdown)

        assertTrue(plain.contains("Before."))
        assertTrue(plain.contains("After."))
        assertFalse(plain.contains("val secret"))
        assertFalse(plain.contains("```"))
    }

    @Test
    fun `flattens table pipes and separator rows`() {
        val markdown = """
            | Name | Value |
            | --- | --- |
            | Alpha | 1 |
        """.trimIndent()

        val plain = VoiceTextFormatter.toPlainText(markdown)

        assertFalse(plain.contains("|"))
        assertFalse(plain.contains("---"))
        assertTrue(plain.contains("Name Value"))
        assertTrue(plain.contains("Alpha 1"))
    }

    @Test
    fun `speech output drops bare urls`() {
        val plain = VoiceTextFormatter.toPlainText(
            "Visit https://example.com now.",
            forSpeech = true
        )

        assertEquals("Visit now.", plain)
    }

    @Test
    fun `stream filter drops fenced code across chunks`() {
        val filter = SpeechTextFilter()

        assertEquals("", filter.filter("```kotlin"))
        assertEquals("", filter.filter("val secret = 1"))
        assertEquals("", filter.filter("```"))
        assertEquals("Done.", filter.filter("**Done.**"))
    }

    @Test
    fun `stream filter strips inline markdown from a chunk`() {
        val filter = SpeechTextFilter()

        assertEquals("Hello world.", filter.filter("**Hello** world."))
    }
}
