package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.domain.model.SamplerSettings
import com.ai.tinymodels.domain.model.ThinkingMode
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.ToolProvider
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * The LiteRT-LM (.litertlm) implementation of [ChatSession]: wraps a single
 * LiteRT [Conversation] and manages its context window.
 *
 * Responsibilities:
 *  - Build the conversation with the user's sampler settings + prior history
 *    (context restore across app restarts via [ConversationConfig.initialMessages]).
 *  - Track the estimated token budget via [BaseChatSession].
 *  - Stream assistant replies as CUMULATIVE text. LiteRT-LM emits delta
 *    chunks per emission, so this class accumulates them internally.
 *  - Release KV-cache memory via [close] without reloading the model.
 */
class ConversationSession(
    private val conversation: Conversation,
    maxContextTokens: Int,
    initialTokens: Int = 0,
    outputTokens: Int? = null,
    private val createScratch: ((ConversationConfig) -> Conversation)? = null,
    fixedInputTokens: Int = SessionBudget.fixedInstructionTokens(null)
) : BaseChatSession(maxContextTokens, initialTokens, fixedInputTokens, outputTokens) {

    private val closed = AtomicBoolean(false)

    /**
     * Send [text] (with optional attached photo paths) and stream the
     * assistant's reply as CUMULATIVE output.
     *
     * Photos ride as [Content.ImageFile] parts in the same user message
     * (multimodal models like Gemma 3). Text-only turns keep the exact
     * previous String path — zero behavior change when no photo is attached.
     */
    override fun send(text: String, imagePaths: List<String>): Flow<ChatStreamChunk> = flow {
        check(!closed.get()) { "Conversation is closed" }
        if (!inputBudget.fits(SessionBudget.promptTokens(text, imagePaths.size), estimatedTokensInContext)) {
            throw ContextBudgetExceededException()
        }

        TinyLog.i(JOURNEY_TAG, "JOURNEY: prompt sent to model (${text.length} chars, ${imagePaths.size} image(s))")
        countPrompt(text)
        repeat(imagePaths.size) { countImage() }
        val accumulated = StringBuilder()
        var channelThinking = ""
        var countedChannelChars = 0
        try {
            val outgoing = if (imagePaths.isEmpty()) {
                conversation.sendMessageAsync(text)
            } else {
                val parts = imagePaths.map { Content.ImageFile(it) } + Content.Text(text)
                conversation.sendMessageAsync(Message.user(Contents.of(parts)))
            }
            observePromptDispatch()
            outgoing.collect { message ->
                val delta = message.contents.contents
                    .filterIsInstance<Content.Text>()
                    .joinToString(separator = "") { it.text }
                accumulated.append(delta)
                countResponseDelta(delta.length)

                val parsed = ThinkingOutputSeparator.parse(accumulated.toString())
                // Channel updates are cumulative. Do not recount previous reasoning
                // or hide it when a later emission has no channel.
                channelThinking = ThinkingChannelAccumulator.next(
                    previous = channelThinking,
                    snapshot = extractChannelThinking(message)
                )
                val uncountedChannelChars = ThinkingChannelCounter.uncountedChars(
                    previousLength = countedChannelChars,
                    currentLength = channelThinking.length
                )
                if (uncountedChannelChars > 0) {
                    countResponseDelta(uncountedChannelChars)
                    countedChannelChars = channelThinking.length
                }
                emit(if (channelThinking.isBlank()) parsed else mergeThinking(parsed, channelThinking))
            }
            // Query only after the stream completes and while the caller still owns
            // the native lock. Actual KV usage includes template/tool overhead.
            runCatching { conversation.getTokenCount() }.getOrNull()
                ?.takeIf { it > 0 }?.let { estimatedTokensInContext = it }
        } catch (failure: Throwable) {
            // Collector cancellation alone does not necessarily stop the SDK decode.
            cancelNativeDecode()
            throw failure
        }
    }

    /** Asks the engine to stop decoding; never throws. */
    private fun cancelNativeDecode() {
        try {
            conversation.cancelProcess()
        } catch (throwable: Throwable) {
            TinyLog.w(TAG, "Error cancelling native decode: ${throwable.message}")
        }
    }

    private fun extractChannelThinking(message: Message): String {
        val channels = runCatching { message.channels }.getOrDefault(emptyMap())
        if (channels.isEmpty()) return ""
        return channels.entries
            .filter { (key, value) ->
                value.isNotBlank() && key.lowercase().let {
                    it.contains("thought") || it.contains("think") || it.contains("reason")
                }
            }
            .joinToString("\n\n") { it.value.trim() }
    }

    private fun mergeThinking(parsed: ChatStreamChunk, channelThinking: String): ChatStreamChunk {
        if (parsed.thinking.isNotBlank()) return parsed
        val thinking = channelThinking.trim()
        if (thinking.isEmpty()) return parsed
        val segments = buildList {
            add(ChatSegment(ChatSegment.Type.THINKING, thinking))
            addAll(parsed.segments.filter { it.type == ChatSegment.Type.ANSWER })
        }
        val answer = segments.filter { it.type == ChatSegment.Type.ANSWER }.joinToString("") { it.text }
        return ChatStreamChunk(answer = answer, thinking = thinking, segments = segments)
    }

    /** Release this conversation's KV-cache memory. The engine stays loaded. */
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        cancelNativeDecode()
        try {
            conversation.close()
        } catch (throwable: Throwable) {
            TinyLog.w(TAG, "Error closing conversation: ${throwable.message}")
        }
    }

    /**
     * Generate each digest section on a clean scratch conversation. The caller
     * owns the native lock, and rebuilds from Room after this method. Release
     * the live KV first: some backends allow a single session per engine, and
     * even when they do not, two caches can exceed phone memory.
     */
    override suspend fun summarizeOlderTurns(older: List<ChatTurn>): String? {
        val factory = createScratch ?: return null
        if (older.isEmpty()) return null
        val digestTokens = minOf(
            SessionBudget.digestTokenBudget(maxContextTokens),
            SessionBudget.outputLimit(maxContextTokens)
        )
        val inputBytes = maxContextTokens - digestTokens - SCRATCH_TEMPLATE_HEADROOM
        val transcriptSliceBytes = (inputBytes - SessionBudget.SUMMARIZE_PROMPT.utf8Bytes()) / 2
        if (transcriptSliceBytes <= 0 ||
            older.sumOf { it.text.length.toLong() } > transcriptSliceBytes.toLong() * MAX_SUMMARY_PASSES
        ) return null
        val slices = splitTranscript(summarizeTranscript(older), transcriptSliceBytes) ?: return null

        return try {
            currentCoroutineContext().ensureActive()
            if (!closed.compareAndSet(false, true)) return null
            conversation.close() // No decode running; do not cancel a successfully completed turn.

            var digest: String? = null
            for (slice in slices) {
                currentCoroutineContext().ensureActive()
                val prompt = buildString {
                    append(SessionBudget.SUMMARIZE_PROMPT)
                    digest?.let { append("Summary from previous parts:\n").append(it).append("\n\n") }
                    append(slice)
                }
                // Use UTF-8 byte length as a conservative bound for text, then
                // leave separate template and native output room. Never skip a
                // slice and return a digest that falsely claims to cover it.
                if (prompt.utf8Bytes() > inputBytes) return null
                val answer = factory(
                    ConversationConfig(
                        automaticToolCalling = false,
                        thinkingConfig = ThinkingConfig(false),
                        maxOutputToken = digestTokens
                    )
                ).use { scratch ->
                    currentCoroutineContext().ensureActive()
                    // Blocking SDK call on the caller's IO dispatcher. It drains
                    // native work before use closes the handle, even if the
                    // surrounding coroutine was cancelled during this pass.
                    scratch.sendMessage(prompt).contents.contents
                        .filterIsInstance<Content.Text>()
                        .joinToString(separator = "") { it.text }
                }
                currentCoroutineContext().ensureActive()
                digest = SessionBudget.acceptDigest(
                    ThinkingOutputSeparator.parse(answer).answer,
                    digestTokens
                ) ?: return null
            }
            digest
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            TinyLog.w(TAG, "LiteRT compaction failed (${failure.javaClass.simpleName})")
            null
        }
    }

    companion object {
        private const val TAG = "ConversationSession"
        private const val SCRATCH_TEMPLATE_HEADROOM = 64
        private const val MAX_SUMMARY_PASSES = 16

        private fun String.utf8Bytes(): Int = toByteArray(Charsets.UTF_8).size

        /** Preserve the entire prefix or decline to persist a digest. */
        private fun splitTranscript(transcript: String, maxBytes: Int): List<String>? {
            val slices = ArrayList<String>()
            var start = 0
            var end = 0
            var bytes = 0
            while (end < transcript.length) {
                val codePoint = transcript.codePointAt(end)
                val next = end + Character.charCount(codePoint)
                val cost = when {
                    codePoint <= 0x7f -> 1
                    codePoint <= 0x7ff -> 2
                    codePoint <= 0xffff -> 3
                    else -> 4
                }
                if (cost > maxBytes) return null
                if (bytes + cost > maxBytes) {
                    slices.add(transcript.substring(start, end))
                    if (slices.size >= MAX_SUMMARY_PASSES) return null
                    start = end
                    bytes = 0
                }
                bytes += cost
                end = next
            }
            if (end > start) slices.add(transcript.substring(start, end))
            return slices
        }

        // Same tag as ChatViewModel/WebSearchToolSet so one logcat filter
        // (adb logcat -s TinyModelsJourney) shows the entire turn.
        private const val JOURNEY_TAG = "TinyModelsJourney"

        /**
         * Build a session from an [Engine], restoring prior [history] and applying
         * [sampler]. History is trimmed to the most recent turns that fit the budget
         * (sliding window) so reopening a long chat cannot overflow the KV cache.
         * [priorSummary] (a compaction digest of older, summarized-away turns)
         * is folded into the system instruction so the model keeps the gist.
         */
        fun create(
            engine: Engine,
            systemInstruction: String?,
            history: List<ChatTurn>,
            sampler: SamplerSettings,
            maxContextTokens: Int,
            priorSummary: String? = null,
            /** Model-callable tools (e.g. web search). Empty = no tool overhead. */
            tools: List<ToolProvider> = emptyList(),
            /** Whether model reasoning should be shown or suppressed when supported. */
            thinkingMode: ThinkingMode = ThinkingMode.ANSWER_ONLY,
            maxOutputTokens: Int? = null,
            pendingInputTokens: Int = 0,
            toolSchemaTokens: Int? = null
        ): ConversationSession {
            val effectiveSystemInstruction =
                SessionBudget.foldSystemInstruction(systemInstruction, priorSummary)
            val fixedTokens = SessionBudget.fixedInstructionTokens(effectiveSystemInstruction) +
                (toolSchemaTokens ?: tools.size * SessionBudget.TOOL_TOKEN_OVERHEAD)
            val outputTokens = SessionBudget.outputLimit(maxContextTokens, maxOutputTokens)
            if (!SessionBudget.fitsInput(maxContextTokens, fixedTokens, pendingInputTokens, outputTokens)) {
                throw ContextBudgetExceededException()
            }
            val trimmed = SessionBudget.historyForSession(
                history, maxContextTokens, fixedTokens, pendingInputTokens, outputTokens
            )
            val initialMessages = trimmed.map { turn ->
                when (turn.role) {
                    ChatTurn.Role.USER -> turn.toUserMessage()
                    ChatTurn.Role.ASSISTANT -> Message.model(turn.text)
                }
            }
            val config = ConversationConfig(
                systemInstruction = effectiveSystemInstruction?.let { Contents.of(Content.Text(it)) },
                initialMessages = initialMessages,
                tools = tools,
                // The runtime executes tool calls (e.g. web search) itself and
                // feeds results back — the app just streams the final text.
                automaticToolCalling = tools.isNotEmpty(),
                samplerConfig = SamplerConfig(
                    topK = sampler.topK,
                    topP = sampler.topP,
                    temperature = sampler.temperature
                ),
                thinkingConfig = ThinkingConfig(thinkingMode.thinkingEnabled),
                maxOutputToken = outputTokens
            )
            // Log configuration shape, never the prompt or message contents.
            val toolNames = tools.joinToString { it.javaClass.simpleName }
            val priorSummaryLabel = priorSummary?.let { "${it.length} chars" } ?: "none"
            TinyLog.i(
                JOURNEY_TAG,
                "JOURNEY: conversation handed to engine — " +
                    "systemPromptChars=${effectiveSystemInstruction?.length ?: 0}, " +
                    "tools=${tools.size}[$toolNames], " +
                    "automaticToolCalling=${tools.isNotEmpty()}, " +
                    "history=${trimmed.size}/${history.size} turns, " +
                    "priorSummary=$priorSummaryLabel, " +
                    "sampler(temp=${sampler.temperature}, topK=${sampler.topK}, topP=${sampler.topP}), " +
                    "maxContextTokens=$maxContextTokens"
            )
            val conversation = engine.createConversation(config)
            val initialTokens = fixedTokens + trimmed.sumOf {
                SessionBudget.promptTokens(it.text, it.imagePaths.size)
            }
            return ConversationSession(
                conversation, maxContextTokens, initialTokens, outputTokens, engine::createConversation, fixedTokens
            )
        }

        /** A user turn as a runtime message, with photos as image parts. */
        internal fun ChatTurn.toUserMessage(): Message =
            if (imagePaths.isEmpty()) {
                Message.user(text)
            } else {
                val parts = imagePaths.map { Content.ImageFile(it) } + Content.Text(text)
                Message.user(Contents.of(parts))
            }

        /** Formats older turns for the compaction summarization prompt. */
        internal fun summarizeTranscript(older: List<ChatTurn>): String =
            older.joinToString("\n") {
                val photo = if (it.imagePaths.isNotEmpty()) " [photo attached]" else ""
                (if (it.role == ChatTurn.Role.USER) "User: " else "Assistant: ") + it.text + photo
            }
    }
}
