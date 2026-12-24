package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.ToolCallRequest
import com.ai.tinymodels.core.inference.tools.ToolParameter
import com.ai.tinymodels.core.inference.tools.ToolSpec
import com.ai.tinymodels.domain.model.SamplerSettings
import com.ai.tinymodels.domain.model.ThinkingMode
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

private class FakeEngine(override val supportsTools: Boolean = true, override val supportsPhotos: Boolean = false) : LlamaEngine {
    override val contextTokens = 4096
    val prompts = mutableListOf<LlamaPrompt>()
    val replies = ArrayDeque<suspend ((ChatStreamChunk) -> Boolean) -> LlamaReply>()
    var maxTokens = 0
    var sampler: SamplerSettings? = null

    fun reply(text: String, thinking: String = "", vararg calls: ToolCallRequest) {
        replies += { onText ->
            val chunk = LlamaReply.chunk(text, thinking)
            onText(chunk)
            LlamaReply(chunk, calls.toList(), 50, 10, 5)
        }
    }

    override suspend fun countTokens(prompt: LlamaPrompt) = 1234
    override suspend fun generate(prompt: LlamaPrompt, maxTokens: Int, sampler: SamplerSettings, onText: (ChatStreamChunk) -> Boolean): LlamaReply {
        prompts += prompt
        this.maxTokens = maxTokens
        this.sampler = sampler
        return replies.removeFirst()(onText)
    }
    override suspend fun close() = Unit

    fun messages(round: Int = prompts.lastIndex): List<JSONObject> =
        JSONArray(prompts[round].messagesJson).let { array -> List(array.length()) { array.getJSONObject(it) } }
}

class LlamaChatSessionTest {
    private val engine = FakeEngine()
    private val ran = mutableListOf<Map<String, String>>()
    private val clock = object : ChatTool {
        override val spec = ToolSpec("clock", "Tells the time", listOf(ToolParameter("zone", "Time zone")))
        override suspend fun run(arguments: Map<String, String>): String { ran += arguments; return "12:00" }
    }
    private fun session(engine: FakeEngine = this.engine, build: SessionRequest.() -> SessionRequest = { this }) =
        LlamaChatSession(engine, SessionRequest(4096, systemInstruction = "Be brief").build())
    private fun roles(round: Int = engine.prompts.lastIndex) = engine.messages(round).map { it.getString("role") }

    @Test fun sendsInstructionsHistoryAndTheNewMessageInOrder() = runTest {
        engine.reply("Hello")
        val chunks = session { copy(history = listOf(
            ChatTurn(ChatTurn.Role.USER, "one"), ChatTurn(ChatTurn.Role.ASSISTANT, "two")
        ), priorSummary = "They like tea") }.send("three").toList()
        assertEquals("Hello", chunks.last().answer)
        assertEquals(listOf("system", "user", "assistant", "user"), roles())
        assertTrue(engine.messages()[0].getString("content").contains("They like tea"))
        assertEquals("three", engine.messages()[3].getString("content"))
        assertNull(engine.prompts.single().toolsJson)
    }

    @Test fun theNextTurnRepeatsTheVisibleAnswerButNotTheThinking() = runTest {
        val session = session()
        engine.reply("Answer", thinking = "private notes")
        session.send("first").collect()
        engine.reply("Again")
        session.send("second").collect()
        assertEquals(listOf("system", "user", "assistant", "user"), roles())
        assertEquals("Answer", engine.messages()[2].getString("content"))
        assertFalse(engine.prompts.last().messagesJson.contains("private notes"))
    }

    @Test fun usesTheChosenThinkingModeSamplerAndReplyLimit() = runTest {
        engine.reply("x")
        val sampler = SamplerSettings(temperature = 0.2, topK = 9, topP = 0.5)
        session { copy(thinkingMode = ThinkingMode.ANSWER_ONLY, sampler = sampler, maxOutputTokens = 77) }.send("q").collect()
        assertFalse(engine.prompts.single().thinking)
        assertEquals(sampler, engine.sampler)
        assertEquals(77, engine.maxTokens)
    }

    @Test fun theUsageGaugeShowsTheRealTokenCount() = runTest {
        val session = session()
        engine.reply("Answer")
        session.send("first").collect()
        assertEquals(1234, session.estimatedTokensInContext)
    }

    @Test fun runsAToolTheModelAskedForAndAnswersWithItsResult() = runTest {
        engine.reply("", "need the time", ToolCallRequest("clock", mapOf("zone" to "UTC")))
        engine.reply("It is noon")
        val chunks = session { copy(tools = listOf(clock)) }.send("time?").toList()
        assertEquals(listOf(mapOf("zone" to "UTC")), ran)
        assertEquals("It is noon", chunks.last().answer)
        assertTrue(chunks.last().thinking.contains("need the time"))
        assertEquals(listOf("system", "user", "assistant", "tool"), roles())
        val call = engine.messages()[2].getJSONArray("tool_calls").getJSONObject(0)
        assertEquals("clock", call.getJSONObject("function").getString("name"))
        assertEquals("UTC", JSONObject(call.getJSONObject("function").getString("arguments")).getString("zone"))
        assertEquals(call.getString("id"), engine.messages()[3].getString("tool_call_id"))
        assertTrue(engine.messages()[3].getString("content").contains("12:00"))
        assertEquals("clock", JSONArray(engine.prompts[0].toolsJson).getJSONObject(0).getJSONObject("function").getString("name"))
        assertFalse("the template lists the tools itself", engine.messages(0)[0].getString("content").contains("clock"))
    }

    @Test fun toolTrafficIsNotKeptInTheConversation() = runTest {
        val session = session { copy(tools = listOf(clock)) }
        engine.reply("", "", ToolCallRequest("clock", emptyMap()))
        engine.reply("Noon")
        session.send("time?").collect()
        engine.reply("Bye")
        session.send("thanks").collect()
        assertEquals(listOf("system", "user", "assistant", "user"), roles())
    }

    @Test fun aModelThatKeepsCallingToolsIsStopped() = runTest {
        repeat(3) { engine.reply("", "", ToolCallRequest("clock", emptyMap())) }
        session { copy(tools = listOf(clock)) }.send("time?").collect()
        assertEquals(2, ran.size)
        assertEquals(3, engine.prompts.size)
        assertTrue(engine.messages().last().getString("content").contains("used all your tool calls"))
    }

    @Test fun anUnknownToolIsExplainedToTheModel() = runTest {
        engine.reply("", "", ToolCallRequest("teleport", emptyMap()))
        engine.reply("Sorry")
        session { copy(tools = listOf(clock)) }.send("go").collect()
        assertTrue(engine.messages().last().getString("content").contains("teleport"))
        assertTrue(ran.isEmpty())
    }

    @Test fun modelsWithoutToolTemplatesUseThePromptFormat() = runTest {
        val plain = FakeEngine(supportsTools = false)
        plain.reply("""<tool_call>{"name":"clock","arguments":{"zone":"UTC"}}</tool_call>""")
        plain.reply("Noon")
        val chunks = session(plain) { copy(tools = listOf(clock)) }.send("time?").toList()
        assertEquals(1, ran.size)
        assertEquals("Noon", chunks.last().answer)
        assertNull(plain.prompts[0].toolsJson)
        assertTrue(plain.messages(0)[0].getString("content").contains("clock"))
        assertTrue(chunks.none { it.answer.contains("<tool_call>") })
    }

    @Test fun aStoppedReplyKeepsWhatWasSaid() = runTest {
        val session = session()
        val shown = CompletableDeferred<Unit>()
        engine.replies += { onText -> onText(LlamaReply.chunk("Half an ans", "")); shown.complete(Unit); awaitCancellation() }
        val job = launch { session.send("first").collect() }
        shown.await()
        job.cancelAndJoin()
        engine.reply("ok")
        session.send("second").collect()
        assertEquals("Half an ans", engine.messages()[2].getString("content"))
    }

    @Test fun aMessageThatCannotFitIsRefusedAndForgotten() = runTest {
        val session = session()
        val before = session.estimatedTokensInContext
        val failure = runCatching { session.send("x".repeat(40_000)).collect() }.exceptionOrNull()
        assertTrue(failure is ContextBudgetExceededException)
        assertEquals(before, session.estimatedTokensInContext)
        assertTrue(engine.prompts.isEmpty())
    }

    @Test fun photosAreRefusedClearly() = runTest {
        val failure = runCatching { session().send("look", listOf("/photo.jpg")).collect() }.exceptionOrNull()
        assertTrue(failure?.message.orEmpty().contains("photo", ignoreCase = true))
        assertTrue(engine.prompts.isEmpty())
    }

    @Test fun aPhotoIsSentWithItsQuestionAndStaysInTheChat() = runTest {
        val seeing = FakeEngine(supportsPhotos = true)
        val photo = File.createTempFile("photo", ".jpg").apply { deleteOnExit() }.path
        val session = session(seeing)
        seeing.reply("A cat")
        session.send("What is it?", listOf(photo)).collect()
        assertEquals(listOf(photo), seeing.prompts[0].photos)
        val parts = seeing.messages()[1].getJSONArray("content")
        assertEquals("photo", parts.getJSONObject(0).getString("type"))
        assertEquals("What is it?", parts.getJSONObject(1).getString("text"))
        seeing.reply("Yes")
        session.send("Sure?").collect()
        assertEquals("the engine recognises it and does not read it again", listOf(photo), seeing.prompts[1].photos)
    }

    @Test fun anOldPhotoThatWasDeletedIsMentionedInsteadOfFailing() = runTest {
        val seeing = FakeEngine(supportsPhotos = true)
        val photo = File.createTempFile("photo", ".jpg")
        val session = session(seeing)
        seeing.reply("A cat")
        session.send("What is it?", listOf(photo.path)).collect()
        photo.delete()
        seeing.reply("Yes")
        session.send("Sure?").collect()
        assertTrue(seeing.prompts[1].photos.isEmpty())
        assertTrue(seeing.messages()[1].getString("content").contains("photo unavailable"))
    }

    @Test fun aNewPhotoThatIsMissingIsAnError() = runTest {
        val seeing = FakeEngine(supportsPhotos = true)
        assertTrue(runCatching { session(seeing).send("look", listOf("/gone.jpg")).collect() }.isFailure)
        assertTrue(seeing.prompts.isEmpty())
    }

    @Test fun aClosedSessionDoesNotStartAReply() = runTest {
        val session = session().also { it.close() }
        assertTrue(runCatching { session.send("hi").collect() }.exceptionOrNull() is IllegalStateException)
    }

    @Test fun olderTurnsAreSummarizedByTheModel() = runTest {
        engine.reply("They planned a trip.")
        val digest = session().summarizeOlderTurns(listOf(ChatTurn(ChatTurn.Role.USER, "Let us plan a trip")))
        assertEquals("They planned a trip.", digest)
        assertTrue(engine.prompts.single().messagesJson.contains("plan a trip"))
    }

    @Test fun aFailedSummaryIsNotAnError() = runTest {
        engine.replies += { throw IllegalStateException("no") }
        assertNull(session().summarizeOlderTurns(listOf(ChatTurn(ChatTurn.Role.USER, "a"))))
    }

    // Gemma and Mistral templates refuse a prompt whose roles do not alternate.
    @Test fun aStoppedReplyDoesNotLeaveTwoUserMessagesInARow() = runTest {
        engine.reply("Hello")
        session { copy(history = listOf(
            ChatTurn(ChatTurn.Role.USER, "one"), ChatTurn(ChatTurn.Role.ASSISTANT, "two"), ChatTurn(ChatTurn.Role.USER, "stopped")
        )) }.send("next").collect()
        assertEquals(listOf("system", "user", "assistant", "user"), roles())
        assertEquals("stopped\n\nnext", engine.messages().last().getString("content"))
    }

    @Test fun aReplyStoppedBeforeItsFirstWordDoesNotBreakTheNextMessage() = runTest {
        val session = session()
        val started = CompletableDeferred<Unit>()
        engine.replies += { _ -> started.complete(Unit); awaitCancellation() }
        val job = launch { session.send("first").collect() }
        started.await()
        job.cancelAndJoin()
        engine.reply("Again")
        session.send("second").collect()
        assertEquals(listOf("system", "user"), roles())
        assertEquals("first\n\nsecond", engine.messages().last().getString("content"))
    }

    @Test fun joinedMessagesKeepAllTheirPhotos() = runTest {
        val engine = FakeEngine(supportsPhotos = true)
        val photos = List(2) { File.createTempFile("photo", ".jpg").apply { deleteOnExit() }.path }
        engine.reply("Two photos")
        session(engine) { copy(history = listOf(ChatTurn(ChatTurn.Role.USER, "one", listOf(photos[0])))) }.send("two", listOf(photos[1])).collect()
        assertEquals(photos, engine.prompts.single().photos)
        val parts = engine.messages().last().getJSONArray("content")
        assertEquals(listOf("photo", "photo", "text"), List(parts.length()) { parts.getJSONObject(it).getString("type") })
    }
}
