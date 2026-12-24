package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.inference.gguf.GgufCompaction
import com.ai.tinymodels.core.inference.gguf.GgufDigestAttempt
import com.ai.tinymodels.core.inference.tools.PromptMessage
import com.ai.tinymodels.core.inference.tools.PromptToolProtocol
import com.ai.tinymodels.core.inference.tools.PromptToolRunner
import com.ai.tinymodels.core.inference.tools.toJson
import com.ai.tinymodels.domain.model.SamplerSettings
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * A chat on our own llama.cpp engine.
 *
 * Every turn sends the whole conversation; the engine compares it with what is still in its memory
 * and only reads the new part.
 */
internal class LlamaChatSession(
    private val engine: LlamaEngine,
    private val request: SessionRequest
) : BaseChatSession(
    request.maxContextTokens,
    initialTokens = fixedTokens(engine, request) + keptHistory(engine, request).sumOf(::cost),
    fixedInputTokens = fixedTokens(engine, request),
    maxOutputTokens = request.maxOutputTokens
) {
    private val instructions = instructions(engine, request)
    private val nativeTools = engine.supportsTools && request.tools.isNotEmpty()
    private val toolsJson = if (!nativeTools) null else JSONArray(
        request.tools.map { JSONObject().put("type", "function").put("function", it.spec.toJson()) }
    ).toString()
    private val turnsLock = Any()
    private var turns = keptHistory(engine, request)
    @Volatile private var closed = false

    override fun send(text: String, imagePaths: List<String>): Flow<ChatStreamChunk> = callbackFlow {
        launch {
            var admitted = false
            var latest = ChatStreamChunk.EMPTY
            try {
                check(!closed) { "Session is closed" }
                require(imagePaths.isEmpty() || engine.supportsPhotos) { "This model cannot read photos" }
                require(imagePaths.all { File(it).isFile }) { "The photo is missing" }
                val current = ChatTurn(ChatTurn.Role.USER, text, imagePaths.toList())
                if (!inputBudget.fits(cost(current))) throw ContextBudgetExceededException()
                val conversation = synchronized(turnsLock) {
                    val kept = SessionBudget.historyForSession(
                        turns.map { withAvailablePhotos(engine, it) }, maxContextTokens, inputBudget.fixedTokens, cost(current), inputBudget.outputTokens
                    )
                    turns = kept + current
                    estimatedTokensInContext = inputBudget.fixedTokens + turns.sumOf(::cost)
                    turns
                }
                admitted = true
                reply(conversation) { chunk ->
                    val grown = chunk.answer.length + chunk.thinking.length - latest.answer.length - latest.thinking.length
                    if (grown > 0) countResponseDelta(grown)
                    latest = chunk
                    trySend(chunk)
                }
                record(latest)
                admitted = false
                refreshTokenCount()
                close()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                TinyLog.w(TAG, "Reply failed (${failure.javaClass.simpleName}: ${failure.message})")
                close(failure)
            } finally {
                // What the user already saw stays part of the conversation.
                if (admitted) record(latest)
            }
        }
        awaitClose()
    }.buffer(Channel.UNLIMITED)

    private suspend fun reply(conversation: List<ChatTurn>, emit: (ChatStreamChunk) -> Unit) {
        val base = messages(conversation)
        if (nativeTools) {
            LlamaToolLoop(request.tools, MAX_TOOL_CALLS, MAX_TOOL_RESULT_CHARS).run(
                generate = { extra, onText -> generate(base + extra, onText) }, emit = emit
            )
        } else if (request.tools.isNotEmpty()) {
            // The template has no place for tools, so they are described in the instructions and the
            // call is found in the answer text.
            var chunk = ChatStreamChunk.EMPTY
            PromptToolRunner(request.tools, MAX_TOOL_CALLS, MAX_TOOL_RESULT_CHARS).run(
                round = { extra, onText ->
                    chunk = ChatStreamChunk.EMPTY
                    var stopped = false
                    val reply = generate(base + extra.map(::toMessage)) {
                        if (it.photoPercent != null) return@generate emit(it).let { true }
                        chunk = it
                        stopped = onText(it.answer)
                        !stopped
                    }
                    if (!stopped) chunk = reply.chunk
                    chunk.answer
                },
                parse = { chunk },
                emit = emit
            )
        } else {
            emit(generate(base) { emit(it); true }.chunk)
        }
    }

    private suspend fun generate(messages: List<LlamaMessage>, onText: (ChatStreamChunk) -> Boolean): LlamaReply =
        engine.generate(prompt(messages), inputBudget.outputTokens, request.sampler, onText)

    private fun record(reply: ChatStreamChunk) = synchronized(turnsLock) {
        // Thinking and tool traffic are not repeated to the model on later turns.
        if (reply.answer.isNotEmpty()) turns = turns + ChatTurn(ChatTurn.Role.ASSISTANT, reply.answer)
        estimatedTokensInContext = inputBudget.fixedTokens + turns.sumOf(::cost)
    }

    private suspend fun refreshTokenCount() {
        try {
            estimatedTokensInContext = engine.countTokens(prompt(messages(synchronized(turnsLock) { turns })))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            TinyLog.w(TAG, "Token count failed: ${failure.message}") // the estimate stays
        }
    }

    override fun close() { closed = true }

    override suspend fun summarizeOlderTurns(older: List<ChatTurn>): String? =
        GgufCompaction.digest(older, maxContextTokens) { transcript, maxSummaryTokens ->
            try {
                val prompt = LlamaPrompt(
                    toJson(listOf(LlamaMessage("system", SessionBudget.SUMMARIZE_PROMPT.trim()), LlamaMessage("user", transcript))),
                    toolsJson = null, thinking = false
                )
                val reply = engine.generate(prompt, maxSummaryTokens, SamplerSettings(temperature = 0.2)) { true }
                GgufDigestAttempt(reply.chunk.answer, success = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                TinyLog.w(TAG, "Summary failed: ${failure.message}")
                GgufDigestAttempt(null, success = false)
            }
        }

    private fun messages(conversation: List<ChatTurn>): List<LlamaMessage> =
        listOfNotNull(instructions?.let { LlamaMessage("system", it) }) + alternating(conversation).map {
            LlamaMessage(if (it.role == ChatTurn.Role.USER) "user" else "assistant", it.text, photos = it.imagePaths)
        }

    private fun prompt(messages: List<LlamaMessage>) =
        LlamaPrompt(toJson(messages), toolsJson, request.thinkingMode.thinkingEnabled, messages.flatMap { it.photos })

    private companion object {
        const val TAG = "LlamaChatSession"
        const val MAX_TOOL_CALLS = 2
        const val MAX_TOOL_RESULT_CHARS = 1_000

        /**
         * A stopped or failed reply leaves two questions in a row. Some templates (Gemma, Mistral) refuse
         * that, which would break every later message of the chat, so neighbours are shown as one.
         */
        fun alternating(turns: List<ChatTurn>): List<ChatTurn> = turns.fold(emptyList()) { joined, turn ->
            val last = joined.lastOrNull()?.takeIf { it.role == turn.role } ?: return@fold joined + turn
            val text = listOf(last.text, turn.text).filter { it.isNotBlank() }.joinToString("\n\n")
            joined.dropLast(1) + ChatTurn(turn.role, text, last.imagePaths + turn.imagePaths)
        }
        fun cost(turn: ChatTurn) = SessionBudget.promptTokens(turn.text, turn.imagePaths.size)

        fun toMessage(message: PromptMessage) =
            LlamaMessage(if (message.role == PromptMessage.Role.USER) "user" else "assistant", message.content)

        fun instructions(engine: LlamaEngine, request: SessionRequest): String? {
            val tools = request.tools.takeIf { it.isNotEmpty() && !engine.supportsTools }
                ?.let { PromptToolProtocol.instructions(it.map { tool -> tool.spec }) }
            val system = listOfNotNull(request.systemInstruction?.takeIf { it.isNotBlank() }, tools).joinToString("\n\n")
            return SessionBudget.foldSystemInstruction(system, request.priorSummary)
        }

        fun fixedTokens(engine: LlamaEngine, request: SessionRequest): Int =
            SessionBudget.fixedInstructionTokens(instructions(engine, request)) +
                if (engine.supportsTools) request.tools.sumOf { SessionBudget.promptTokens(it.spec.toJson().toString(), 0) } else 0

        /** An older photo can be gone, or the model unable to see. Say so instead of dropping the turn. */
        fun withAvailablePhotos(engine: LlamaEngine, turn: ChatTurn): ChatTurn {
            val available = if (engine.supportsPhotos) turn.imagePaths.filter { File(it).isFile } else emptyList()
            if (available.size == turn.imagePaths.size) return turn
            val text = listOf(turn.text, "[Earlier photo unavailable]").filter { it.isNotBlank() }.joinToString("\n")
            return ChatTurn(turn.role, text, available)
        }

        fun keptHistory(engine: LlamaEngine, request: SessionRequest): List<ChatTurn> = SessionBudget.historyForSession(
            request.history.map { withAvailablePhotos(engine, it) },
            request.maxContextTokens, fixedTokens(engine, request), request.pendingInputTokens, request.maxOutputTokens
        )

        fun content(message: LlamaMessage): Any =
            if (message.photos.isEmpty()) message.content
            else JSONArray(message.photos.map { JSONObject().put("type", "photo") } + JSONObject().put("type", "text").put("text", message.content))

        fun toJson(messages: List<LlamaMessage>): String = JSONArray(messages.map { message ->
            JSONObject().put("role", message.role).put("content", content(message)).apply {
                message.toolCallId?.let { put("tool_call_id", it) }
                if (message.toolCalls.isNotEmpty()) put("tool_calls", JSONArray(message.toolCalls.map { (id, call) ->
                    JSONObject().put("id", id).put("type", "function").put(
                        "function",
                        JSONObject().put("name", call.name).put("arguments", JSONObject(call.arguments).toString())
                    )
                }))
            }
        }).toString()
    }
}
