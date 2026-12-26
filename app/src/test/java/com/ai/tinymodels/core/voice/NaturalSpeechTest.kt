package com.ai.tinymodels.core.voice

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NaturalSpeechTest {
    // --- text ---
    @Test
    fun `text is cleaned the way the voices were trained`() {
        assertEquals("<en>Hello world.</en>", VoiceText.prepare("  Hello   world ", "en"))
        assertEquals("<en>Is it?</en>", VoiceText.prepare("Is it ?", "en"))
        assertEquals("<en>one-two \"three\" it's.</en>", VoiceText.prepare("one—two “three” it’s", "en"))
        assertEquals("<en>mail me at home.</en>", VoiceText.prepare("mail me@home 😀", "en"))
        assertEquals("<en>for example, tea.</en>", VoiceText.prepare("e.g., tea", "en"))
        // Accents are separate characters for these voices.
        assertEquals("<es>an\u0303o.</es>", VoiceText.prepare("año", "es"))
    }

    @Test
    fun `text without anything to say gives nothing`() {
        assertNull(VoiceText.prepare(" 😀 \n", "en"))
        assertNull(VoiceText.prepare("---", "en"))
    }

    @Test
    fun `long text is cut at sentences and never in the middle of one that fits`() {
        assertEquals(listOf("One two. Three four.", "Five six."), VoiceText.pieces("One two. Three four. Five six.", 22))
        assertEquals(listOf("Dr. Who came. He left."), VoiceText.pieces("Dr. Who came. He left.", 40))
        val long = "word ".repeat(100).trim()
        val pieces = VoiceText.pieces(long, 60)
        assertTrue(pieces.all { it.length <= 60 })
        assertEquals(long, pieces.joinToString(" "))
        assertEquals(listOf("一つ目。", "二つ目。"), VoiceText.pieces("一つ目。二つ目。", 5))
    }

    // --- files ---
    private fun voiceFile(speakers: Int): ByteArray {
        val floats = speakers * (50 * 256 + 8 * 16)
        return ByteBuffer.allocate(48 + floats * 4).order(ByteOrder.LITTLE_ENDIAN).apply {
            longArrayOf(speakers.toLong(), 50, 256, speakers.toLong(), 8, 16).forEach(::putLong)
            repeat(floats) { putFloat(it.toFloat()) }
        }.array()
    }

    @Test
    fun `each voice gets its own style`() {
        val styles = VoiceStyles.read(voiceFile(3))
        assertEquals(3, styles.count)
        assertEquals(12_800f, styles.speech(1)[0])
        assertEquals(12_800, styles.speech(1).size)
        assertEquals(3 * 12_800f + 2 * 128, styles.duration(2)[0])
        assertEquals(128, styles.duration(2).size)
    }

    @Test
    fun `a damaged voice file is refused`() {
        for (bytes in listOf(ByteArray(10), voiceFile(2).copyOf(500), voiceFile(2).also { it[0] = 9 })) {
            assertTrue(runCatching { VoiceStyles.read(bytes) }.exceptionOrNull() is java.io.IOException)
        }
    }

    @Test
    fun `letters become the numbers the model knows`() {
        val table = ByteBuffer.allocate(65_536 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(65_536) { table.putInt(-1) }
        table.putInt('a'.code * 4, 60).putInt(' '.code * 4, 2)
        val letters = VoiceLetters.read(table.array())
        // An unknown letter keeps its place, one outside the table has none.
        assertArrayEquals(longArrayOf(60, 2, 60, -1), letters.ids("a aé\uD83D\uDE00"))
    }

    @Test
    fun `the wav file has the right header and loudness`() {
        val out = ByteArrayOutputStream()
        writeWav(floatArrayOf(0f, 1f, -1f, 2f), 44_100, out)
        val bytes = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44 + 8, bytes.capacity())
        assertEquals("RIFF", String(out.toByteArray(), 0, 4))
        assertEquals(44_100, bytes.getInt(24))
        assertEquals(listOf(0, 32_767, -32_767, 32_767), (0 until 4).map { bytes.getShort(44 + it * 2).toInt() })
    }

    // --- lifetime ---
    private class FakeEngine : VoiceEngine {
        var closed = false
        val gate = CompletableDeferred<Unit>()
        val said = mutableListOf<String>()
        override suspend fun speak(text: String, language: String, speaker: Int, speed: Float): FloatArray {
            gate.await()
            check(!closed)
            said += text
            return FloatArray(3)
        }
        override fun close() { closed = true }
    }

    @Test
    fun `the voice loads once and leaves memory when its last screen closes`() = runTest {
        val engines = mutableListOf<FakeEngine>()
        val host = NaturalVoiceHost(StandardTestDispatcher(testScheduler), backgroundScope) { FakeEngine().also { it.gate.complete(Unit); engines += it } }
        val chat = Any(); val voiceMode = Any()
        host.retain(chat); host.retain(voiceMode)
        host.warm()
        assertEquals(1, engines.size)
        assertEquals(emptyList<String>(), engines.single().said)
        host.warm()
        host.speak("one", "en", 0, 1f); host.speak("two", "en", 0, 1f)
        assertEquals(1, engines.size)
        host.release(chat); testScheduler.runCurrent()
        assertEquals(false, engines.single().closed)
        host.release(voiceMode); testScheduler.runCurrent()
        assertTrue(engines.single().closed)
        // Nobody is listening any more, so nothing may be loaded again.
        assertNull(host.speak("three", "en", 0, 1f))
        assertEquals(1, engines.size)
    }

    @Test
    fun `leaving while a sentence is being made waits before freeing`() = runTest {
        val engine = FakeEngine()
        val host = NaturalVoiceHost(StandardTestDispatcher(testScheduler), backgroundScope) { engine }
        val owner = Any()
        host.retain(owner)
        val speaking = async { host.speak("one", "en", 0, 1f) }
        testScheduler.runCurrent()
        host.release(owner); testScheduler.runCurrent()
        assertEquals(false, engine.closed)
        engine.gate.complete(Unit); testScheduler.runCurrent()
        speaking.await()
        assertTrue(engine.closed)
    }

    @Test
    fun `missing or damaged voice files never crash`() = runTest {
        val host = NaturalVoiceHost(StandardTestDispatcher(testScheduler), backgroundScope) { throw java.io.IOException("gone") }
        host.retain(this)
        assertNull(host.speak("one", "en", 0, 1f))
    }
}
