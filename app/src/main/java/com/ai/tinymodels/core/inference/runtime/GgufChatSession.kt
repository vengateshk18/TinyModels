package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.inference.gguf.GgufCompaction
import com.ai.tinymodels.core.inference.gguf.GgufDigestAttempt
import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.PromptMessage
import com.ai.tinymodels.core.inference.tools.PromptToolProtocol
import com.ai.tinymodels.core.inference.tools.PromptToolRunner
import com.dark.gguf_lib.GGMLEngine
import com.dark.gguf_lib.models.GenerationEvent
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * GGUF (llama.cpp) [ChatSession] backed by [GGMLEngine].
 *
 * GGMLEngine has no per-session history API, so this class renders the full
 * transcript into a JSON array on every [send] (same strategy as MediaPipe).
 * Tokens are accumulated internally and emitted as CUMULATIVE text.
 *
 * The stream lifecycle mirrors ToolNeuron's InferenceService.collectFlow
 * discipline: collection happens inside a child job so [awaitClose] can stop
 * the native decode loop the moment the collector goes away (stop button,
 * session swap, ViewModel cleared). An abandoned decode is exactly what makes
 * a later runtime close()/initialize() free llama.cpp weights from under it —
 * a use-after-free the JVM reports as SIGSEGV, not a catchable exception.
 */
class GgufChatSession(
    private val engine: GGMLEngine,
    private val runtime: GgufRuntime,
    request: SessionRequest,
) : BaseChatSession(
    request.maxContextTokens, initialTokensFor(request),
    SessionBudget.fixedInstructionTokens(foldedInstruction(request)), request.maxOutputTokens
) {

    private val tools: List<ChatTool> = request.tools
    private val system = foldedInstruction(request)
    private val fixedTokens = inputBudget.fixedTokens
    private val thinkingMode = request.thinkingMode
    private val generationTokens = inputBudget.outputTokens

    /** Serializes transcript mutations (collector thread vs stream job). */
    private val transcriptLock = Any()

    private val turns = ArrayDeque<ChatTurn>()
    private val closed = AtomicBoolean(false)

    init {
        val trimmed = trimmedHistoryFor(request)
        synchronized(transcriptLock) { turns.addAll(trimmed) }
        TinyLog.i(
            JOURNEY_TAG,
            "JOURNEY: GGUF session created — history=${trimmed.size}/${request.history.size} turns, " +
                "maxContextTokens=${request.maxContextTokens}, maxTokens=$generationTokens"
        )
    }

    override fun send(text: String, imagePaths: List<String>): Flow<ChatStreamChunk> = callbackFlow {
        if (closed.get()) {
            close(IllegalStateException("Session is closed"))
            return@callbackFlow
        }
        val current = ChatTurn(ChatTurn.Role.USER, text, imagePaths.toList())
        val history = synchronized(transcriptLock) { turns.toList() }.map(::availableHistoryTurn)
        val decoding = AtomicBoolean(false)
        var admitted = false
        var latest = ChatStreamChunk.EMPTY
        val recorded = AtomicBoolean(false)
        // True once the engine reports a thinking template and thinking is on:
        // such templates pre-open the think block, so the stream has no
        // opening tag. Atomic: set in the stream coroutine, read in finally.
        val openThinking = AtomicBoolean(false)
        val parse: (String) -> ChatStreamChunk = { raw -> ThinkingOutputSeparator.parse(raw, openThinking.get()) }
        val show: (ChatStreamChunk) -> Unit = { chunk ->
            latest = chunk
            trySend(chunk)
        }

        launch {
            try {
                val round = PromptToolRunner.Round { extra, onText ->
                    generateRound(history, current, extra, openThinking, decoding, onAdmitted = { kept, tokens ->
                        synchronized(transcriptLock) {
                            turns.clear()
                            turns.addAll(kept)
                            turns.addLast(current)
                            estimatedTokensInContext = tokens
                            admitted = true
                        }
                    }, onText = onText)
                }
                if (tools.isEmpty()) {
                    round.generate(emptyList()) { raw ->
                        show(parse(raw))
                        false
                    }
                } else {
                    // Tools run outside the engine lock; their full exchange is budgeted on every round.
                    PromptToolRunner(tools).run(round = round, parse = parse, emit = show)
                }
                Log.i("GGUF_LOAD", "send:complete chars=${latest.answer.length}")
                close()
            } catch (e: CancellationException) {
                Log.i("GGUF_LOAD", "send:cancelled chars=${latest.answer.length}")
                throw e
            } catch (t: Throwable) {
                TinyLog.w(TAG, "GGUF generation failed (${t.javaClass.simpleName})")
                close(t)
            } finally {
                // A partial reply still belongs in the transcript (and in the
                // persisted assistant message, which the caller writes from
                // the last emission it saw). Tool exchanges are not kept: the
                // answer already carries what the tool returned.
                if (admitted && recorded.compareAndSet(false, true)) {
                    synchronized(transcriptLock) {
                        // Never restore hidden thinking or ephemeral tool traffic as a visible answer.
                        if (latest.answer.isNotEmpty()) turns.addLast(ChatTurn(ChatTurn.Role.ASSISTANT, latest.answer))
                        estimatedTokensInContext = fixedTokens + turns.sumOf { cost(it) }
                    }
                }
            }
        }

        awaitClose {
            // Collector cancelled (stop button / conversation replaced / VM
            // cleared): tell the native decode loop to stop. Without this the
            // decode keeps running on its detached thread, and the next
            // unload/reload frees the weights from under it.
            try {
                if (decoding.get()) engine.stopGeneration()
            } catch (t: Throwable) {
                TinyLog.w(TAG, "stopGeneration after cancel failed: ${t.message}")
            }
        }
    }.buffer(Channel.UNLIMITED)

    /**
     * One decode over the transcript plus any tool exchange ([extra]). [onText] gets the
     * cumulative raw text; when it returns true the native loop is told to stop and the
     * rest of its output is ignored. The flow is still drained, so the engine lock is
     * released only after llama.cpp has really returned.
     */
    private suspend fun generateRound(
        history: List<ChatTurn>,
        current: ChatTurn,
        extra: List<PromptMessage>,
        openThinking: AtomicBoolean,
        decoding: AtomicBoolean,
        onAdmitted: (List<ChatTurn>, Int) -> Unit,
        onText: (String) -> Boolean,
    ): String {
        // Include the folded system+digest+tool schema, every assistant call and synthetic tool
        // result, current text and all current image embeddings before touching native state.
        val required = extra.sumOf { SessionBudget.promptTokens(it.content, 0) } + cost(current)
        if (!inputBudget.fits(required)) {
            throw ContextBudgetExceededException()
        }
        val kept = SessionBudget.historyForSession(history, maxContextTokens, fixedTokens, required, generationTokens)
        val roundTurns = kept + current
        val paths = roundTurns.flatMap { it.imagePaths }
        val accumulated = StringBuilder()
        var stopRequested = false
        runtime.withEngineLock {
            val marker = if (paths.isEmpty()) null else {
                check(engine.isVlmLoaded) { "Photo input requires a loaded vision projector" }
                checkNotNull(engine.getVlmDefaultMarker().takeIf { it.isNotBlank() }) { "Vision projector has no media marker" }
            }
            // Read all retained images, in exactly the order of their markers. Silently dropping a
            // missing file shifts every following bitmap onto the wrong message.
            val images = paths.map { File(it).readBytes() }
            val messagesJson = buildMessagesJson(roundTurns, marker, extra)
            onAdmitted(kept, fixedTokens + required + kept.sumOf { cost(it) })
            // Full transcript is sent each time; reset stale KV state before native prefill.
            runCatching { engine.resetKvCache() }
                .onFailure { Log.w("GGUF_LOAD", "resetKvCache failed: ${it.message}") }
            runCatching {
                if (engine.supportsThinking()) {
                    engine.setThinkingEnabled(thinkingMode.thinkingEnabled)
                    openThinking.set(thinkingMode.thinkingEnabled)
                }
            }.onFailure { Log.w("GGUF_LOAD", "setThinkingEnabled failed: ${it.message}") }
            val flow = if (images.isEmpty()) engine.generateMultiTurnFlow(messagesJson, generationTokens)
            else engine.generateVlmFlow(messagesJson, images, generationTokens, emptyList(), null, com.dark.gguf_lib.ImageQuality.HIGH)
            decoding.set(true)
            try {
                observePromptDispatch()
                flow.collect { event ->
                    when (event) {
                        is GenerationEvent.Token -> {
                            if (!stopRequested && event.text.isNotEmpty()) {
                                accumulated.append(event.text)
                                countResponseDelta(event.text.length)
                                if (onText(accumulated.toString())) {
                                    stopRequested = true
                                    runCatching { engine.stopGeneration() }
                                        .onFailure { Log.w("GGUF_LOAD", "stopGeneration for tool call failed: ${it.message}") }
                                }
                            }
                        }
                        // Terminal — the same contract as ToolNeuron's
                        // IGenerationCallback.onError. Logging and
                        // continuing past a broken turn leaves the next
                        // send talking to a native side that abandoned
                        // mid-prefill. A stop we asked for is not a failure.
                        is GenerationEvent.Error ->
                            if (!stopRequested) throw RuntimeException(event.message)
                        else -> {}
                    }
                }
            } catch (cancelled: CancellationException) {
                // The collector and stream job may observe cancellation in either order.
                // Stop inside the engine lock as well, before any later request can own it.
                runCatching { engine.stopGeneration() }
                throw cancelled
            } finally {
                decoding.set(false)
            }
        }
        return accumulated.toString()
    }

    /** Nothing native persists per [GgufChatSession] itself. */
    override fun close() {
        closed.set(true)
        TinyLog.i(TAG, "GGUF session closed (model stays loaded)")
    }

    /**
     * One-shot (non-streaming) summarization of older turns, used by the
     * context-compaction flow. Returns null on failure — the caller then
     * falls back to the plain sliding-window trim.
     *
     * The vendored engine owns the summarize call (`compact`), which runs the
     * model outside the live chat turn. Everything the app decides —
     * transcript, token ceiling, acceptance — lives in [GgufCompaction] so it
     * stays unit-tested.
     */
    override suspend fun summarizeOlderTurns(older: List<ChatTurn>): String? =
        runtime.withEngineLock {
            GgufCompaction.digest(older, maxContextTokens) { transcript, maxSummaryTokens ->
                try {
                    if (SessionBudget.fixedInstructionTokens(SessionBudget.SUMMARIZE_PROMPT).toLong() +
                        SessionBudget.promptTokens(transcript, 0) + maxSummaryTokens > maxContextTokens
                    ) return@digest GgufDigestAttempt(null, success = false)
                    val result = engine.compact(
                        transcript,
                        maxSummaryTokens,
                        SessionBudget.SUMMARIZE_PROMPT,
                    ) { }
                    GgufDigestAttempt(result.summary, result.success)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    TinyLog.w(TAG, "GGUF compaction failed (${throwable.javaClass.simpleName})")
                    GgufDigestAttempt(null, success = false)
                }
            }
        }

    private fun buildMessagesJson(
        turns: List<ChatTurn>,
        vlmMarker: String?,
        extra: List<PromptMessage>,
    ): String {
        val arr = JSONArray()
        // A literal projector marker in chat/tool content is text, not another image slot.
        fun literal(text: String): String =
            if (vlmMarker == null || vlmMarker !in text) text else text.replace(vlmMarker, "·")
        if (!system.isNullOrBlank()) {
            arr.put(JSONObject().apply {
                put("role", "system")
                put("content", literal(system))
            })
        }
        for (turn in turns) {
            val content = VlmPromptMarker.apply(literal(turn.text), vlmMarker, turn.imagePaths.size)
            arr.put(JSONObject().apply {
                put("role", if (turn.role == ChatTurn.Role.USER) "user" else "assistant")
                put("content", content)
            })
        }
        for (message in extra) {
            arr.put(JSONObject().apply {
                put("role", if (message.role == PromptMessage.Role.USER) "user" else "assistant")
                put("content", literal(message.content))
            })
        }
        return arr.toString()
    }

    companion object {
        private const val TAG = "GgufChatSession"

        // Same tag as ChatViewModel so one logcat filter shows the entire turn.
        private const val JOURNEY_TAG = "TinyModelsJourney"

        private fun cost(turn: ChatTurn) = SessionBudget.promptTokens(turn.text, turn.imagePaths.size)

        private fun foldedInstruction(request: SessionRequest) =
            SessionBudget.foldSystemInstruction(systemWithTools(request), request.priorSummary)

        // Retain the historical question and answer if its private image has since been
        // cleaned up. Do not debit absent embeddings or imply the model can still see them.
        // A missing *new* attachment, by contrast, fails the send instead of weakening it.
        private fun availableHistoryTurn(turn: ChatTurn): ChatTurn {
            if (turn.imagePaths.isEmpty()) return turn
            val available = turn.imagePaths.filter { File(it).isFile }
            return if (available.size == turn.imagePaths.size) turn else turn.copy(
                text = listOf(turn.text, "[Earlier photo unavailable]").filter { it.isNotBlank() }.joinToString("\n"),
                imagePaths = available,
            )
        }

        private fun trimmedHistoryFor(request: SessionRequest) = SessionBudget.historyForSession(
            request.history.map(::availableHistoryTurn), request.maxContextTokens,
            SessionBudget.fixedInstructionTokens(foldedInstruction(request)),
            request.pendingInputTokens, request.maxOutputTokens
        )

        /** Tools are described in the system prompt; llama.cpp templates have no tool slot here. */
        private fun systemWithTools(request: SessionRequest): String? {
            if (request.tools.isEmpty()) return request.systemInstruction
            return listOfNotNull(
                request.systemInstruction?.takeIf { it.isNotBlank() },
                PromptToolProtocol.instructions(request.tools.map { it.spec })
            ).joinToString("\n\n")
        }

        private fun initialTokensFor(request: SessionRequest) =
            SessionBudget.fixedInstructionTokens(foldedInstruction(request)) + trimmedHistoryFor(request).sumOf { cost(it) }
    }
}
