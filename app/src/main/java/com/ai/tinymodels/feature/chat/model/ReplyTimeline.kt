package com.ai.tinymodels.feature.chat.model

import androidx.compose.runtime.Immutable
import com.ai.tinymodels.core.inference.runtime.ChatSegment
import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.domain.model.WebSearchResult

/** USING_TOOL covers on-device tools; web lookups keep their own SEARCHING steps. */
enum class ReplyPhase { PREPARING, SEARCHING, USING_TOOL, THINKING, RESPONDING }
enum class ReplyOutcome { RUNNING, COMPLETE, CANCELLED, FAILED }
enum class SearchOutcome { FOUND, EMPTY, BLOCKED, FAILED }

@Immutable
data class ReplyStep(
    val phase: ReplyPhase,
    val startedAtNanos: Long,
    val durationMs: Long? = null,
    val query: String? = null,
    val results: List<WebSearchResult> = emptyList(),
    /** Only pages for which the search backend returned readable content. */
    val openedUrls: List<String> = emptyList(),
    val searchOutcome: SearchOutcome? = null,
    /** The explicit open_page argument; an attempt alone is not a successful read. */
    val requestedUrl: String? = null,
    /** The tool a USING_TOOL step ran, by its model-facing name (never its input or output). */
    val toolName: String? = null
)

/**
 * Observed intervals, not estimates of what the model was doing before its first
 * output. Monotonic timestamps are local to this process; never saved to Room.
 */
@Immutable
data class ReplyTimeline(
    val startedAtNanos: Long,
    val steps: List<ReplyStep>,
    val outcome: ReplyOutcome = ReplyOutcome.RUNNING
) {
    val activePhase: ReplyPhase?
        get() = if (outcome == ReplyOutcome.RUNNING) steps.lastOrNull()?.phase else null

    internal fun onChunk(previous: ChatStreamChunk, chunk: ChatStreamChunk): ReplyTimeline {
        if (activePhase == null || activePhase == ReplyPhase.SEARCHING || activePhase == ReplyPhase.USING_TOOL) return this
        // The runtime sends cumulative snapshots. A repeated thinking snapshot
        // alongside a growing answer is NOT another thinking interval. If both
        // arrive together, only the last observable channel has a known start.
        val answer = chunk.answer.length > previous.answer.length && chunk.answer.isNotBlank()
        val thinking = chunk.thinking.length > previous.thinking.length && chunk.thinking.isNotBlank()
        val next = when {
            thinking && (!answer || chunk.segments.lastOrNull()?.type == ChatSegment.Type.THINKING) ->
                ReplyPhase.THINKING
            answer -> ReplyPhase.RESPONDING
            else -> return this
        }
        if (activePhase == next) return this
        return advance(ReplyStep(next, System.nanoTime()))
    }

    internal fun advance(next: ReplyStep, current: ReplyStep = steps.last()): ReplyTimeline =
        copy(steps = closeLast(current, next.startedAtNanos) + next)

    internal fun finish(result: ReplyOutcome, now: Long = System.nanoTime()): ReplyTimeline =
        if (activePhase == null) this
        else copy(steps = closeLast(steps.last(), now), outcome = result)

    private fun closeLast(step: ReplyStep, now: Long): List<ReplyStep> =
        steps.dropLast(1) + step.copy(durationMs = (now - step.startedAtNanos).coerceAtLeast(0) / 1_000_000L)

    internal companion object {
        fun start(now: Long = System.nanoTime()) =
            ReplyTimeline(now, listOf(ReplyStep(ReplyPhase.PREPARING, now)))
    }
}
