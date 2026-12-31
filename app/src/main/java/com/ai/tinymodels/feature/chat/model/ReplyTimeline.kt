package com.ai.tinymodels.feature.chat.model

import androidx.compose.runtime.Immutable
import com.ai.tinymodels.core.inference.runtime.ChatSegment
import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.domain.model.WebSearchResult

/** USING_TOOL covers on-device tools; web lookups keep their own SEARCHING steps. */
enum class ReplyPhase { PREPARING, SEARCHING, USING_TOOL, THINKING, RESPONDING }
enum class ReplyPreparation { PROMPT_SENT, RESUMING }
enum class ReplyOutcome { RUNNING, COMPLETE, CANCELLED, FAILED }
enum class SearchOutcome { FOUND, EMPTY, BLOCKED, FAILED }

/** Labels and counts actually supplied for this turn, not a claim the model read or used them. */
@Immutable
data class ReplyInputs(
    val skills: List<String> = emptyList(),
    val availableTools: List<String> = emptyList(),
    val photoCount: Int = 0,
    val hasSummary: Boolean = false,
    val hasCustomInstructions: Boolean = false,
    val webSourceCount: Int = 0,
    /** Names of the files the answer was looked up in. */
    val documents: List<String> = emptyList()
) {
    val hasAttachments: Boolean get() = photoCount > 0 || documents.isNotEmpty()

    /** Use for live and stored metadata. Never pass skill bodies, paths, prompts, or tool data. */
    internal fun bounded(): ReplyInputs = copy(
        skills = skills.take(MAX_LABELS).mapNotNull(::skillLabel).distinct(),
        availableTools = availableTools.take(MAX_LABELS).filter { TOOL_NAME.matches(it) }.distinct(),
        photoCount = photoCount.coerceIn(0, MAX_COUNT),
        webSourceCount = webSourceCount.coerceIn(0, MAX_COUNT),
        documents = documents.take(MAX_LABELS).mapNotNull(::skillLabel).distinct()
    )

    internal companion object {
        const val MAX_LABELS = 32
        const val MAX_COUNT = 1024
        private val spacing = Regex("""[\p{Z}\p{Cc}\p{Cf}&&[^\u200C\u200D]]+""")
        private val pathLike = Regex("""(?i)^(?:[/\\]|[.~]{1,2}[/\\]|[a-z]:[/\\]|[a-z][a-z0-9+.-]*://|(?:file|content|data|mailto):)""")

        private fun skillLabel(value: String): String? {
            val label = spacing.replace(value, " ").trim()
            if (label.isEmpty() || pathLike.containsMatchIn(label)) return null
            val end = label.offsetByCodePoints(0, minOf(80, label.codePointCount(0, label.length)))
            return label.substring(0, end).trimEnd()
        }

        internal val TOOL_NAME = Regex("[a-z_]{1,40}")
    }
}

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
    /** The tool invoked by the model, including named web search/page calls. No arguments or output. */
    val toolName: String? = null,
    val preparation: ReplyPreparation? = null
)

/**
 * Observed intervals, not estimates of what the model was doing before its first
 * output. Monotonic timestamps are local to this process; never saved to Room.
 */
@Immutable
data class ReplyTimeline(
    val startedAtNanos: Long,
    val steps: List<ReplyStep>,
    val outcome: ReplyOutcome = ReplyOutcome.RUNNING,
    /** Null on legacy turns and when submission was not observed. */
    val inputs: ReplyInputs? = null
) {
    val activePhase: ReplyPhase?
        get() = if (outcome == ReplyOutcome.RUNNING) steps.lastOrNull()?.phase else null

    internal fun promptDispatched(supplied: ReplyInputs, now: Long = System.nanoTime()): ReplyTimeline {
        if (activePhase == null || steps.any { it.preparation == ReplyPreparation.PROMPT_SENT }) return this
        return advance(ReplyStep(ReplyPhase.PREPARING, now, preparation = ReplyPreparation.PROMPT_SENT))
            .copy(inputs = supplied.bounded())
    }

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
