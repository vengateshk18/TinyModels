package com.ai.tinymodels.core.inference.runtime

/**
 * Splits raw model output into ordered thinking and answer segments.
 *
 * Supports `<think>...</think>` blocks, including multiple interleaved
 * blocks and an unclosed trailing think block (common during streaming).
 */
object ThinkingOutputSeparator {

    private val THINK_OPEN = "<think>"
    private val THINK_CLOSE = "</think>"

    /**
     * @param openThinking the model's prompt already opened a think block, so
     * text with no `<think>` tag is reasoning, not the answer.
     */
    fun parse(rawInput: String, openThinking: Boolean = false): ChatStreamChunk {
        val raw = withoutPartialTrailingTag(rawInput)
        if (raw.isEmpty()) return ChatStreamChunk.EMPTY
        if (!raw.contains(THINK_OPEN)) {
            // Templates that pre-open the think block in the prompt (Qwen3,
            // R1 distills) stream reasoning with no opening tag. Without this
            // the reasoning shows (and is spoken) as the answer until the
            // closing tag finally arrives.
            if (openThinking || raw.contains(THINK_CLOSE)) {
                return parse(THINK_OPEN + raw, openThinking = false)
            }
            return ChatStreamChunk.fromAnswer(raw)
        }

        val segments = mutableListOf<ChatSegment>()
        var cursor = 0

        while (cursor < raw.length) {
            val openIdx = raw.indexOf(THINK_OPEN, cursor)
            if (openIdx == -1) {
                val answer = raw.substring(cursor).trim()
                if (answer.isNotEmpty()) {
                    segments.add(ChatSegment(ChatSegment.Type.ANSWER, answer))
                }
                break
            }

            if (openIdx > cursor) {
                val answer = raw.substring(cursor, openIdx).trim()
                if (answer.isNotEmpty()) {
                    segments.add(ChatSegment(ChatSegment.Type.ANSWER, answer))
                }
            }

            val thinkStart = openIdx + THINK_OPEN.length
            val closeIdx = raw.indexOf(THINK_CLOSE, thinkStart)
            if (closeIdx == -1) {
                val thinking = raw.substring(thinkStart).trim()
                if (thinking.isNotEmpty()) {
                    segments.add(ChatSegment(ChatSegment.Type.THINKING, thinking))
                }
                cursor = raw.length
                break
            }

            val thinking = raw.substring(thinkStart, closeIdx).trim()
            if (thinking.isNotEmpty()) {
                segments.add(ChatSegment(ChatSegment.Type.THINKING, thinking))
            }
            cursor = closeIdx + THINK_CLOSE.length
        }

        if (segments.isEmpty()) return ChatStreamChunk.EMPTY

        // Text emitted BEFORE the first reasoning block is a lead-in to that
        // reasoning, not the answer. Fold it into `thinking` here so the
        // canonical fields (which are what get persisted) match what the bubble
        // draws: otherwise the preamble renders in the thinking block live and
        // jumps into the answer card after the Room round-trip.
        val firstThinking = segments.indexOfFirst { it.type == ChatSegment.Type.THINKING }
        val answerSegments = if (firstThinking < 0) {
            segments.filter { it.type == ChatSegment.Type.ANSWER }
        } else {
            segments.drop(firstThinking).filter { it.type == ChatSegment.Type.ANSWER }
        }
        val thinkingSegments = if (firstThinking < 0) {
            emptyList()
        } else {
            segments.take(firstThinking).filter { it.type == ChatSegment.Type.ANSWER } +
                segments.drop(firstThinking).filter { it.type == ChatSegment.Type.THINKING }
        }

        // Blocks are separate paragraphs; joining with "" glued interleaved
        // answers into "answer 1answer 2".
        val answer = answerSegments.joinToString("\n\n") { it.text }
        val thinking = thinkingSegments.joinToString("\n\n") { it.text }

        return ChatStreamChunk(answer = answer, thinking = thinking, segments = segments)
    }

    /**
     * While streaming, a tag can arrive split ("<thi"). Hide a trailing
     * proper prefix of either tag so it never flashes in the bubble or is
     * spoken; the next emission completes it (or proves it was plain text).
     */
    private fun withoutPartialTrailingTag(raw: String): String {
        val lt = raw.lastIndexOf('<')
        if (lt < 0) return raw
        val tail = raw.substring(lt)
        val isPartial = (THINK_OPEN.startsWith(tail) && tail != THINK_OPEN) ||
            (THINK_CLOSE.startsWith(tail) && tail != THINK_CLOSE)
        return if (isPartial) raw.substring(0, lt) else raw
    }
}
