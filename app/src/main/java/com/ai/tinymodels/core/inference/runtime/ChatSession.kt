package com.ai.tinymodels.core.inference.runtime

import kotlinx.coroutines.flow.Flow

/** A prior turn, used to restore a conversation's context after reopen. */
data class ChatTurn(val role: Role, val text: String, val imagePaths: List<String> = emptyList()) {
    enum class Role { USER, ASSISTANT }
}

internal class ContextBudgetExceededException : IllegalArgumentException("Model context budget exceeded")

/** The immutable admission limits used by both the runtime and its caller. */
data class SessionInputBudget(
    val windowTokens: Int,
    val fixedTokens: Int = SessionBudget.fixedInstructionTokens(null),
    val outputTokens: Int = SessionBudget.outputLimit(windowTokens)
) {
    fun fits(incoming: Int, occupied: Int = fixedTokens): Boolean =
        SessionBudget.fitsInput(windowTokens, maxOf(fixedTokens, occupied), incoming, outputTokens)
}

/**
 * One live conversation with a loaded model — the contract every runtime's
 * session implements, so the chat layer never touches runtime specifics.
 *
 * Core contract: [send] emits CUMULATIVE text (the full reply so far), never
 * deltas; consumers replace their display buffer on every emission. Both
 * LiteRT-LM and MediaPipe emit deltas natively, so each session implementation
 * accumulates internally.
 */
interface ChatSession {
    val inputBudget: SessionInputBudget? get() = null

    /** Estimated tokens currently occupying the context window. */
    val estimatedTokensInContext: Int

    /** True when estimated usage exceeds the high-water mark (80% of budget). */
    val isContextNearFull: Boolean

    /**
     * Send [text] (with optional attached photo paths) and stream cumulative
     * reply output. [ChatStreamChunk.answer] is the user-visible answer;
     * [ChatStreamChunk.thinking] contains model reasoning when available.
     */
    fun send(text: String, imagePaths: List<String> = emptyList()): Flow<ChatStreamChunk>

    /** Release this conversation's KV-cache memory. The model stays loaded. */
    fun close()

    /**
     * One-shot (non-streaming) summarization of older turns, used by the
     * context-compaction flow. Returns null on failure — the caller then
     * falls back to the plain sliding-window trim.
     */
    suspend fun summarizeOlderTurns(older: List<ChatTurn>): String?
}

/**
 * Shared session bookkeeping: token accounting and the context high-water
 * mark, identical for every runtime so the usage gauge behaves the same
 * regardless of which engine serves the chat.
 */
abstract class BaseChatSession(
    protected val maxContextTokens: Int,
    initialTokens: Int = 0,
    fixedInputTokens: Int = SessionBudget.fixedInstructionTokens(null),
    maxOutputTokens: Int? = null
) : ChatSession {

    final override val inputBudget = SessionInputBudget(
        maxContextTokens, fixedInputTokens, SessionBudget.outputLimit(maxContextTokens, maxOutputTokens)
    )

    final override var estimatedTokensInContext: Int = initialTokens
        protected set

    final override val isContextNearFull: Boolean
        get() = estimatedTokensInContext >= maxContextTokens * HIGH_WATER_RATIO

    /** Counts a sent prompt. */
    protected fun countPrompt(text: String) {
        estimatedTokensInContext += SessionBudget.promptTokens(text, 0)
    }

    /** Counts one attached photo (vision encoder output). */
    protected fun countImage() {
        estimatedTokensInContext += SessionBudget.IMAGE_TOKEN_COST
    }

    private var replyCharacterRemainder = 0

    /** Counts streamed reply characters without losing partial tokens between callbacks. */
    protected fun countResponseDelta(chars: Int) {
        val total = replyCharacterRemainder + chars.toLong()
        estimatedTokensInContext += (total / SessionBudget.CHARS_PER_TOKEN).toInt()
        replyCharacterRemainder = (total % SessionBudget.CHARS_PER_TOKEN).toInt()
    }

    companion object {
        private const val HIGH_WATER_RATIO = 0.8
    }
}
