package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.documents.isDocument
import com.ai.tinymodels.core.inference.runtime.SessionBudget

internal enum class HeaderPhase {
    NOT_SELECTED, LOADING, FAILED, QUEUED, PREPARING, SEARCHING, BROWSING, THINKING, WRITING, COMPACTING, LISTENING, TRANSCRIBING, SPEAKING, READY
}

internal fun headerPhase(state: ChatUiState, searching: Boolean, transcribing: Boolean = false): HeaderPhase = when {
    state.serverQueued && state.generation == GenerationState.GENERATING -> HeaderPhase.QUEUED
    state.modelLoadProgress?.let { it.stage != ModelLoadProgress.LoadStage.READY } == true ||
        state.model == ModelChipState.Loading -> HeaderPhase.LOADING
    state.model is ModelChipState.Error -> HeaderPhase.FAILED
    state.model == ModelChipState.NotSelected -> HeaderPhase.NOT_SELECTED
    searching -> HeaderPhase.SEARCHING
    state.isCompacting -> HeaderPhase.COMPACTING
    state.generation == GenerationState.GENERATING -> when (state.replyTimeline?.activePhase) {
        ReplyPhase.PREPARING, ReplyPhase.USING_TOOL -> HeaderPhase.PREPARING
        ReplyPhase.SEARCHING -> if (state.replyTimeline.steps.lastOrNull()?.requestedUrl == null) {
            HeaderPhase.SEARCHING
        } else {
            HeaderPhase.BROWSING
        }
        ReplyPhase.THINKING -> HeaderPhase.THINKING
        ReplyPhase.RESPONDING -> HeaderPhase.WRITING
        null -> {
            val last = state.messages.lastOrNull()?.takeIf { it.isStreaming }
            when {
                !last?.text.isNullOrBlank() -> HeaderPhase.WRITING
                !last?.thinking.isNullOrBlank() -> HeaderPhase.THINKING
                else -> HeaderPhase.PREPARING
            }
        }
    }
    transcribing -> HeaderPhase.TRANSCRIBING
    state.isListening -> HeaderPhase.LISTENING
    state.isSpeaking -> HeaderPhase.SPEAKING
    else -> HeaderPhase.READY
}

internal fun usageFraction(used: Int, limit: Int): Float =
    if (limit > 0) (used.toFloat() / limit).coerceIn(0f, 1f) else 0f

/** Local to the open room. Never infer latency from persisted timestamps: a retry may be days later. */
data class ReplyStats(
    val messageId: String,
    val firstAnswerMs: Long?,
    val generationMs: Long,
    val estimatedTokens: Int
) {
    val estimatedTokensPerSecond: Double get() = estimatedTokens * 1_000.0 / generationMs
}

/** Measures the full model call, including prefill and thinking. No prompt or output is retained. */
internal class ReplyTimer(
    private val messageId: String,
    private val nanoTime: () -> Long = System::nanoTime
) {
    private val started = nanoTime()
    private var firstAnswerMs: Long? = null

    fun onChunk(answer: String) {
        if (firstAnswerMs == null && answer.isNotBlank()) firstAnswerMs = elapsedMs()
    }

    fun finish(answer: String, thinking: String): ReplyStats? {
        val duration = elapsedMs()
        if (duration <= 0 || (answer.isEmpty() && thinking.isEmpty())) return null
        return ReplyStats(messageId, firstAnswerMs, duration, textTokens(answer, thinking))
    }

    private fun elapsedMs() = (nanoTime() - started) / 1_000_000L
}

internal fun ChatUiState.latestReplyStats(): ReplyStats? = lastReplyStats?.takeIf { stats ->
    messages.lastOrNull { !it.isUser }?.let { !it.isStreaming && it.id == stats.messageId } == true
}

internal data class ConversationTotals(
    val prompts: Int,
    val replies: Int,
    val photos: Int,
    val sourcedReplies: Int,
    val distinctSources: Int,
    val inputTokens: Long,
    val outputTokens: Long
)

private fun textTokens(answer: String, thinking: String): Int {
    val chars = answer.length + thinking.length
    return if (chars == 0) 0 else (chars / SessionBudget.CHARS_PER_TOKEN).coerceAtLeast(1)
}

internal fun UiChatMessage.estimatedTextTokens(): Int =
    tokenCount?.takeIf { it > 0 && (text.isNotEmpty() || thinking.isNotEmpty()) } ?: textTokens(text, thinking)

internal fun conversationTotals(messages: List<UiChatMessage>): ConversationTotals {
    var prompts = 0
    var replies = 0
    var photos = 0
    var sourcedReplies = 0
    var inputTokens = 0L
    var outputTokens = 0L
    val sources = mutableSetOf<String>()
    for (message in messages) {
        if (message.isStreaming) continue
        if (message.isUser) {
            prompts++
            if (message.imagePath != null) photos++
            inputTokens += message.estimatedTextTokens()
        } else if (message.text.isNotEmpty() || message.thinking.isNotEmpty()) {
            replies++
            outputTokens += message.estimatedTextTokens()
            if (message.webSearchSources.any { !it.isDocument }) {
                sourcedReplies++
                for (source in message.webSearchSources) if (!source.isDocument) sources.add(source.url)
            }
        }
    }
    return ConversationTotals(prompts, replies, photos, sourcedReplies, sources.size, inputTokens, outputTokens)
}
