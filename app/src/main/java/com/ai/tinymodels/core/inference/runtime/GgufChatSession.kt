package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.inference.gguf.GgufCompaction
import com.ai.tinymodels.core.inference.gguf.GgufDigestAttempt
import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.PromptMessage
import com.ai.tinymodels.core.inference.tools.PromptToolProtocol
import com.ai.tinymodels.core.inference.tools.PromptToolRunner
import com.ai.tinymodels.domain.model.SamplerSettings
import com.ai.tinymodels.domain.model.ThinkingMode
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
) : BaseChatSession(request.maxContextTokens, initialTokensFor(request)) {

    private val tools: List<ChatTool> = request.tools
    private val systemInstruction: String? = systemWithTools(request)
    private val priorSummary: String? = request.priorSummary
    private val sampler: SamplerSettings = request.sampler
    private val modelName: String? = request.modelName
    private val thinkingMode: ThinkingMode = request.thinkingMode

    /** Reply budget computed once from the session's context window. */
    private val generationTokens: Int = computeGenerationTokens(request.maxContextTokens)
        .let { maximum -> request.maxOutputTokens?.coerceIn(1, maximum) ?: maximum }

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
        Log.i("GGUF_LOAD", "send:start chars=${text.length} images=${imagePaths.size} turns=${turns.size} tools=${tools.size} loaded=${engine.isLoaded}")
        synchronized(transcriptLock) { turns.addLast(ChatTurn(ChatTurn.Role.USER, text, imagePaths)) }
        countPrompt(text)
        repeat(imagePaths.size) { countImage() }

        // mtmd needs the projector's media marker in the prompt to know where
        // to splice the image embeddings. Read it from the loaded projector
        // (it is model-specific) and only for the turn carrying the bitmaps.
        val vlmMarker = if (imagePaths.isNotEmpty() && engine.isVlmLoaded) {
            engine.getVlmDefaultMarker()
        } else {
            null
        }

        val baseTurns = synchronized(transcriptLock) { turns.toList() }
        val lastRaw = StringBuilder()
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

        val streamJob = launch {
            try {
                if (tools.isEmpty()) {
                    generateRound(baseTurns, emptyList(), vlmMarker, imagePaths, openThinking) { raw ->
                        lastRaw.setLength(0)
                        lastRaw.append(raw)
                        show(parse(raw))
                        false
                    }
                } else {
                    // Tool calls run between rounds, outside the engine lock, so a
                    // slow tool never holds the native engine.
                    PromptToolRunner(tools).run(
                        round = { extra, onText ->
                            generateRound(baseTurns, extra, vlmMarker, imagePaths, openThinking, onText)
                        },
                        parse = parse,
                        emit = show,
                    )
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
                if (recorded.compareAndSet(false, true)) {
                    val reply = latest.answer
                    val raw = lastRaw.toString()
                    if (reply.isNotEmpty()) {
                        synchronized(transcriptLock) {
                            turns.addLast(ChatTurn(ChatTurn.Role.ASSISTANT, reply))
                        }
                    } else if (raw.isNotEmpty()) {
                        // No answer extracted (e.g. unclosed/empty think block) - keep raw
                        // text so history is not lost, but strip think tags.
                        val fallback = raw.replace("<think>", "").replace("</think>", "").trim()
                        if (fallback.isNotEmpty()) {
                            synchronized(transcriptLock) {
                                turns.addLast(ChatTurn(ChatTurn.Role.ASSISTANT, fallback))
                            }
                        }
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
                engine.stopGeneration()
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
        baseTurns: List<ChatTurn>,
        extra: List<PromptMessage>,
        vlmMarker: String?,
        imagePaths: List<String>,
        openThinking: AtomicBoolean,
        onText: (String) -> Boolean,
    ): String {
        extra.lastOrNull()?.takeIf { it.role == PromptMessage.Role.USER }?.let { countPrompt(it.content) }
        val messagesJson = buildMessagesJson(systemInstruction, priorSummary, baseTurns, vlmMarker, extra)
        val accumulated = StringBuilder()
        var stopRequested = false
        // Hold the runtime's engine lock for the whole round so an
        // unload/reload (model swap, memory trim, benchmark) can never
        // touch the weights mid-decode.
        runtime.withEngineLock {
            // Full transcript is sent each time; reset stale KV state to avoid
            // native crashes/state corruption across generations.
            runCatching { engine.resetKvCache() }
                .onFailure { Log.w("GGUF_LOAD", "resetKvCache failed: ${it.message}") }
            runCatching {
                if (engine.supportsThinking()) {
                    engine.setThinkingEnabled(thinkingMode.thinkingEnabled)
                    openThinking.set(thinkingMode.thinkingEnabled)
                }
            }.onFailure { Log.w("GGUF_LOAD", "setThinkingEnabled failed: ${it.message}") }
            val flow = engineFlow(messagesJson, imagePaths)
            Log.i("GGUF_LOAD", "send:collecting maxTokens=$generationTokens extra=${extra.size} vlm=${imagePaths.isNotEmpty() && engine.isVlmLoaded}")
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
                    val result = engine.compact(
                        transcript,
                        maxSummaryTokens,
                        SessionBudget.SUMMARIZE_PROMPT,
                    ) { }
                    GgufDigestAttempt(result.summary, result.success)
                } catch (throwable: Throwable) {
                    TinyLog.w(TAG, "GGUF compaction failed: ${throwable.message}")
                    GgufDigestAttempt(null, success = false)
                }
            }
        }

    /**
     * Route text vs vision traffic the way ToolNeuron's InferenceCoordinator
     * does: images attached + a loaded projector → the VLM flow; plain text
     * otherwise. maxTokens follows the shared generation headroom (25% of the
     * window) while history was already trimmed to the remaining 75% by
     * [trimmedHistoryFor], so the transcript handed to llama.cpp can never
     * overrun the loaded context window.
     */
    private fun engineFlow(messagesJson: String, imagePaths: List<String>): Flow<GenerationEvent> {
        val useVlm = imagePaths.isNotEmpty() && engine.isVlmLoaded
        if (useVlm) {
            val imageBytes = imagePaths.mapNotNull { path ->
                runCatching { File(path).readBytes() }.getOrNull()
            }
            if (imageBytes.isNotEmpty()) {
                return engine.generateVlmFlow(
                    messagesJson = messagesJson,
                    imageData = imageBytes,
                    maxTokens = generationTokens,
                    vtKeys = emptyList(),
                    vlmKvKey = null,
                    imageQuality = com.dark.gguf_lib.ImageQuality.HIGH,
                )
            }
        }
        return engine.generateMultiTurnFlow(messagesJson, generationTokens)
    }

    private fun buildMessagesJson(
        systemInstruction: String?,
        priorSummary: String?,
        turns: List<ChatTurn>,
        vlmMarker: String? = null,
        extra: List<PromptMessage> = emptyList(),
    ): String {
        val arr = JSONArray()
        val system = SessionBudget.foldSystemInstruction(systemInstruction, priorSummary)
        if (!system.isNullOrBlank()) {
            arr.put(JSONObject().apply {
                put("role", "system")
                put("content", system)
            })
        }
        for ((index, turn) in turns.withIndex()) {
            val content = if (
                vlmMarker != null &&
                index == turns.lastIndex &&
                turn.role == ChatTurn.Role.USER
            ) {
                VlmPromptMarker.apply(turn.text, vlmMarker, turn.imagePaths.size)
            } else {
                turn.text
            }
            arr.put(JSONObject().apply {
                put("role", if (turn.role == ChatTurn.Role.USER) "user" else "assistant")
                put("content", content)
            })
        }
        for (message in extra) {
            arr.put(JSONObject().apply {
                put("role", if (message.role == PromptMessage.Role.USER) "user" else "assistant")
                put("content", message.content)
            })
        }
        return arr.toString()
    }

    companion object {
        private const val TAG = "GgufChatSession"

        // Same tag as ChatViewModel so one logcat filter shows the entire turn.
        private const val JOURNEY_TAG = "TinyModelsJourney"

        /** Never hand the engine a zero-token budget when the window is tiny. */
        private const val MIN_GENERATION_TOKENS = 64

        /**
         * Reply budget: the generation-headroom share of the context window,
         * floor-clamped so a stubbornly small window still produces something.
         */
        private fun computeGenerationTokens(maxContextTokens: Int): Int =
            (maxContextTokens * SessionBudget.GENERATION_HEADROOM_RATIO)
                .toInt().coerceAtLeast(MIN_GENERATION_TOKENS)

        /** Same headroom policy as the MediaPipe/LiteRT paths. */
        private fun budgetWindow(request: SessionRequest): Int =
            (request.maxContextTokens * (1 - SessionBudget.GENERATION_HEADROOM_RATIO)).toInt()

        private fun trimmedHistoryFor(request: SessionRequest): List<ChatTurn> =
            SessionBudget.trimToBudget(request.history, budgetWindow(request))

        /** Tools are described in the system prompt; llama.cpp templates have no tool slot here. */
        private fun systemWithTools(request: SessionRequest): String? {
            if (request.tools.isEmpty()) return request.systemInstruction
            return listOfNotNull(
                request.systemInstruction?.takeIf { it.isNotBlank() },
                PromptToolProtocol.instructions(request.tools.map { it.spec })
            ).joinToString("\n\n")
        }

        private fun initialTokensFor(request: SessionRequest): Int {
            val folded = SessionBudget.foldSystemInstruction(
                systemWithTools(request),
                request.priorSummary,
            )
            return trimmedHistoryFor(request).sumOf {
                SessionBudget.estimateTokens(it.text) +
                    it.imagePaths.size * SessionBudget.IMAGE_TOKEN_COST
            } + (folded?.let { SessionBudget.estimateTokens(it) } ?: 0)
        }
    }
}
