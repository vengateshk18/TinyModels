package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelAvatarTest {

    @Test
    fun `initial is the first letter of the model name`() {
        assertEquals("Q", ModelAvatar.initial("org/Qwen3-0.6B"))
        assertEquals("D", ModelAvatar.initial("deepseek"))
    }

    @Test
    fun `imported avatar uses the beginning of the displayed file name`() {
        assertEquals("G", ModelAvatar.initial("Gemma/4B", displayName = "Gemma_4B"))
    }

    @Test
    fun `initial is a question mark for empty or symbol-only ids`() {
        assertEquals("?", ModelAvatar.initial(""))
        assertEquals("?", ModelAvatar.initial("///"))
        assertEquals("?", ModelAvatar.initial("!!!"))
    }

    @Test
    fun `same id always gets the same colour index`() {
        val first = ModelAvatar.colorIndex("org/model", 6)
        val second = ModelAvatar.colorIndex("org/model", 6)

        assertEquals(first, second)
        assertTrue(first in 0 until 6)
    }

    @Test
    fun `different ids usually get different colour indexes`() {
        assertNotEquals(
            ModelAvatar.colorIndex("a", 6),
            ModelAvatar.colorIndex("b", 6)
        )
    }

    @Test
    fun `empty id uses the first colour`() {
        assertEquals(0, ModelAvatar.colorIndex("", 6))
    }

    @Test
    fun `zero palette size falls back to zero`() {
        assertEquals(0, ModelAvatar.colorIndex("model", 0))
    }
}
