package com.ai.tinymodels.feature.chat.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechTextChunkerTest {

    @Test
    fun `recreation after one completed clip retains the following queued sentence`() {
        val chunker = SpeechTextChunker()
        val reply = "The first clip played. The second clip was queued. The third is still coming"
        val queued = chunker.consumeWithOffsets(reply)
        assertEquals(2, queued.size)
        val recreated = SpeechTextChunker()
        recreated.restore(queued.first().end)
        assertEquals(listOf("The second clip was queued."), recreated.consume(reply))
        assertEquals("The third is still coming", recreated.flush())
    }

    @Test
    fun `an early first clip waits for the end of its last word`() {
        val chunker = SpeechTextChunker()
        val text = "There are several pleasant walking routes around the city"
        val early = chunker.consumeWithOffsets(text).single()
        assertEquals("There are several pleasant walking routes around", early.text)
        assertEquals('t', text[early.end])
        assertEquals("the city", chunker.flush(text))
    }

    @Test
    fun `returns empty when no complete sentence is available`() {
        val chunker = SpeechTextChunker()
        assertEquals(emptyList<String>(), chunker.consume("Hello world"))
    }

    @Test
    fun `extracts completed sentences and keeps trailing fragment`() {
        val chunker = SpeechTextChunker()
        val spoken = chunker.consume("Hello world. How are")
        assertEquals(listOf("Hello world."), spoken)
        assertEquals(listOf("How are you?"), chunker.consume("Hello world. How are you?"))
    }

    @Test
    fun `handles exclamation and question marks`() {
        val chunker = SpeechTextChunker()
        assertEquals(
            listOf("Wow!", "Really?"),
            chunker.consume("Wow! Really? Yes")
        )
    }

    @Test
    fun `flush returns remaining text`() {
        val chunker = SpeechTextChunker()
        chunker.consume("Hello world. Partial")
        assertEquals("Partial", chunker.flush())
        assertEquals(null, chunker.flush())
    }

    @Test
    fun `restore continues from saved offset`() {
        val chunker = SpeechTextChunker()
        chunker.consume("Hello world. How are you?")
        val offset = chunker.consumedOffset()

        val restored = SpeechTextChunker()
        restored.restore(offset)

        assertEquals(emptyList<String>(), restored.consume("Hello world. How are you?"))
        assertEquals(listOf("Done!"), restored.consume("Hello world. How are you? Done!"))
    }

    @Test
    fun `trailing period is held back until the next character arrives`() {
        val chunker = SpeechTextChunker()
        // "3." could still become "3.14": must not be spoken yet.
        assertEquals(emptyList<String>(), chunker.consume("Pi is roughly 3."))
        assertEquals(emptyList<String>(), chunker.consume("Pi is roughly 3.14"))
        assertEquals(listOf("Pi is roughly 3.14 or so."), chunker.consume("Pi is roughly 3.14 or so. Next"))
    }

    @Test
    fun `final trailing period is spoken by flush`() {
        val chunker = SpeechTextChunker()
        assertEquals(emptyList<String>(), chunker.consume("All done."))
        assertEquals("All done.", chunker.flush())
    }

    @Test
    fun `abbreviations do not end a chunk`() {
        val chunker = SpeechTextChunker()
        assertEquals(
            listOf("Dr. Smith lives in the U.S. now."),
            chunker.consume("Dr. Smith lives in the U.S. now. Ok")
        )
        assertEquals(
            listOf("Use fruit, e.g. apples, daily."),
            SpeechTextChunker().consume("Use fruit, e.g. apples, daily. Ok")
        )
    }

    @Test
    fun `list numbers do not become their own chunk`() {
        val chunker = SpeechTextChunker()
        assertEquals(
            listOf("Steps:", "1. Mix well.", "2. Bake."),
            chunker.consume("Steps:\n1. Mix well.\n2. Bake.\n3. Eat")
        )
    }

    @Test
    fun `restore clamps negative offsets`() {
        val chunker = SpeechTextChunker()
        chunker.restore(-4)
        assertEquals(0, chunker.consumedOffset())
    }

    @Test
    fun `rewritten text restarts after the common prefix instead of using a stale offset`() {
        val chunker = SpeechTextChunker()
        assertEquals(listOf("Okay so."), chunker.consume("Okay so. Let me"))

        // The parser reclassified the lead-in as reasoning: the answer is new text.
        assertEquals(listOf("Hello there!"), chunker.consume("Hello there! And"))
    }

    @Test
    fun `shorter rewritten text does not skip words`() {
        val chunker = SpeechTextChunker()
        chunker.consume("A long reasoning sentence here. More")

        assertEquals(listOf("Answer one."), chunker.consume("Answer one. Two"))
    }

    @Test
    fun `append-only growth is unaffected`() {
        val chunker = SpeechTextChunker()
        assertEquals(listOf("One."), chunker.consume("One. Tw"))
        assertEquals(listOf("Two."), chunker.consume("One. Two. Th"))
    }

    @Test
    fun `first chunk starts at a clause break instead of waiting for a full sentence`() {
        val chunker = SpeechTextChunker()
        assertEquals(
            listOf("Sure, I can help you with that,"),
            chunker.consume("Sure, I can help you with that, and then explain more of it")
        )
    }

    @Test
    fun `short opening clauses are not split off`() {
        val chunker = SpeechTextChunker()
        assertEquals(emptyList<String>(), chunker.consume("Well, I think so and"))
    }

    @Test
    fun `clause breaks only apply to the first chunk of a message`() {
        val chunker = SpeechTextChunker()
        chunker.consume("Sure, I can help you with that, and")
        assertEquals(
            emptyList<String>(),
            chunker.consume("Sure, I can help you with that, and then, as asked, explain more of it")
        )
    }
}
