package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.domain.model.SamplerSettings
import com.ai.tinymodels.llama.LlamaApi
import com.ai.tinymodels.llama.LlamaListener
import com.ai.tinymodels.llama.LlamaPromptTooLongException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

/** Stands in for libtinyllama.so and records misuse that would crash the real one. */
internal class FakeLlamaApi : LlamaApi {
    val events: MutableList<String> = Collections.synchronizedList(mutableListOf())
    val inside = AtomicInteger()
    @Volatile var overlapped = false
    @Volatile var stopped = CountDownLatch(1)
    @Volatile var started = CountDownLatch(1)
    @Volatile var loadedContext = 0
    var tools = true
    var photos = emptyList<String>()
    var onGenerate: (LlamaListener) -> Unit = { it.done("ok") }

    private fun <T> exclusive(block: () -> T): T {
        if (inside.incrementAndGet() > 1) overlapped = true
        try { return block() } finally { inside.decrementAndGet() }
    }

    override val cpuLibrary = "fake"
    var projector: String? = null
    var compacts = true
    var refuses: String? = null
    var loadFailure: Throwable? = null
    override fun writeCompactProjector(from: ByteArray, to: ByteArray): Boolean {
        events += "compact"
        if (compacts) java.io.File(String(to)).writeText("small")
        return compacts
    }
    override fun load(path: ByteArray, projector: ByteArray?, contextTokens: Int, threads: Int) = exclusive {
        events += "load"; loadFailure?.let { throw it }; check(projector == null || String(projector) != refuses) { "refused" }; loadedContext = contextTokens; this.projector = projector?.let { String(it) }; 7L
    }
    override fun supportsPhotos(handle: Long) = projector != null
    override fun free(handle: Long) = exclusive { events += "free"; Unit }
    override fun stop(handle: Long, requestId: Long) { events += "stop"; stopped.countDown() }
    override fun contextSize(handle: Long) = loadedContext
    override fun supportsTools(handle: Long) = tools
    override fun countTokens(handle: Long, messages: ByteArray, photos: Array<ByteArray>, tools: ByteArray?, thinking: Boolean) = exclusive { messages.size }
    override fun generate(
        handle: Long, requestId: Long, messages: ByteArray, photos: Array<ByteArray>, tools: ByteArray?, thinking: Boolean,
        maxTokens: Int, temperature: Float, topK: Int, topP: Float, listener: LlamaListener
    ) = exclusive { events += "generate"; this.photos = photos.map { String(it) }; started.countDown(); onGenerate(listener) }
}

internal fun LlamaListener.done(text: String, thinking: String = "", tools: String = "", stop: Int = 0) =
    onDone(stop, text.toByteArray(), thinking.toByteArray(), tools.toByteArray(), 20, 5, 3, 1, 1)

class LlamaEngineTest {
    private val api = FakeLlamaApi()
    private val prompt = LlamaPrompt("[]", null, thinking = false)
    private suspend fun open() = NativeLlamaEngine.open(api, "/m.gguf", null, 2048, 4)
    private suspend fun LlamaEngine.ask(onText: (ChatStreamChunk) -> Boolean = { true }) =
        generate(prompt, 100, SamplerSettings(), onText)

    @Test fun textKeepsEmojiAndSplitsThinkingFromTheAnswer() = runBlocking {
        api.onGenerate = { it.onText("வணக்கம் 🙂".toByteArray(), "hmm 🤔".toByteArray()); it.done("வணக்கம் 🙂!", "hmm 🤔") }
        val seen = mutableListOf<ChatStreamChunk>()
        val reply = open().ask { seen += it; true }
        assertEquals("வணக்கம் 🙂", seen.single().answer)
        assertEquals("hmm 🤔", seen.single().thinking)
        assertEquals("வணக்கம் 🙂!", reply.chunk.answer)
        assertEquals(listOf(ChatSegment.Type.THINKING, ChatSegment.Type.ANSWER), reply.chunk.segments.map { it.type })
        assertEquals(20, reply.promptTokens)
        assertEquals(5, reply.reusedTokens)
    }

    @Test fun photosAndTheirProgressPassThrough() = runBlocking {
        val engine = NativeLlamaEngine.open(api, "/m.gguf", "/mmproj.gguf", 2048, 4)
        assertEquals("/mmproj.gguf", api.projector)
        assertTrue(engine.supportsPhotos)
        api.onGenerate = { it.onPhoto(0.25f); it.onPhoto(0.254f); it.onPhoto(1f); it.done("a cat") }
        val seen = mutableListOf<ChatStreamChunk>()
        engine.generate(prompt.copy(photos = listOf("/cat.jpg")), 100, SamplerSettings()) { seen += it; true }
        assertEquals(listOf("/cat.jpg"), api.photos)
        assertEquals("one update for each percent", listOf(25, 100), seen.map { it.photoPercent })
        assertFalse(open().supportsPhotos)
    }

    @Test fun toolCallsAreReadFromTheReply() = runBlocking {
        api.onGenerate = { it.done("", tools = """[{"name":"clock","arguments":"{\"zone\":\"UTC\",\"n\":2}"}]""") }
        val call = open().ask().toolCalls.single()
        assertEquals("clock", call.name)
        assertEquals(mapOf("zone" to "UTC", "n" to "2"), call.arguments)
    }

    @Test fun brokenToolArgumentsDoNotCrash() = runBlocking {
        api.onGenerate = { it.done("", tools = """[{"name":"clock","arguments":"{oops"}]""") }
        assertEquals(emptyMap<String, String>(), open().ask().toolCalls.single().arguments)
    }

    @Test fun aCancelledReplyIsStoppedAndTheNextOneWaitsForIt() = runBlocking {
        val engine = open()
        api.onGenerate = { listener ->
            assertTrue(api.stopped.await(5, TimeUnit.SECONDS))
            Thread.sleep(100) // the native loop takes a moment to notice
            listener.done("late", stop = 3)
        }
        val reply = launch(Dispatchers.Default) { engine.ask() }
        assertTrue(api.started.await(5, TimeUnit.SECONDS))
        withTimeout(2_000) { reply.cancelAndJoin() }
        api.onGenerate = { it.done("next") }
        assertEquals("next", engine.ask().chunk.answer)
        assertFalse("two native calls ran at once", api.overlapped)
    }

    @Test fun closingDuringAReplyStopsItFirstAndFreesOnce() = runBlocking {
        val engine = open()
        api.onGenerate = { listener ->
            assertTrue(api.stopped.await(5, TimeUnit.SECONDS))
            Thread.sleep(100)
            listener.done("", stop = 3)
        }
        val reply = launch(Dispatchers.Default) { runCatching { engine.ask() } }
        assertTrue(api.started.await(5, TimeUnit.SECONDS))
        engine.close()
        engine.close()
        reply.join()
        assertFalse("weights were freed while in use", api.overlapped)
        assertEquals(listOf("load", "generate", "stop", "free"), api.events)
    }

    @Test fun aClosedEngineRefusesWorkInsteadOfUsingFreedMemory() = runBlocking {
        val engine = open()
        engine.close()
        assertTrue(runCatching { engine.ask() }.exceptionOrNull() is IllegalStateException)
        assertTrue(runCatching { engine.countTokens(prompt) }.exceptionOrNull() is IllegalStateException)
        assertFalse(api.events.contains("generate"))
    }

    @Test fun aPromptThatIsTooLongBecomesTheAppsBudgetError() = runBlocking {
        val engine = open()
        api.onGenerate = { throw LlamaPromptTooLongException("too long") }
        assertTrue(runCatching { engine.ask() }.exceptionOrNull() is ContextBudgetExceededException)
    }

    @Test fun aFailedReplyIsReportedAndTheEngineStillWorks() = runBlocking {
        val engine = open()
        api.onGenerate = { throw IllegalStateException("native said no") }
        assertEquals("native said no", runCatching { engine.ask() }.exceptionOrNull()?.message)
        api.onGenerate = { it.done("fine") }
        assertEquals("fine", engine.ask().chunk.answer)
    }
}
