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

    fun parse(raw: String): ChatStreamChunk {
        if (raw.isEmpty()) return ChatStreamChunk.EMPTY
        if (!raw.contains(THINK_OPEN)) {
            if (raw.contains(THINK_CLOSE)) {
                return parse(THINK_OPEN + raw)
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

        val answer = segments
            .filter { it.type == ChatSegment.Type.ANSWER }
            .joinToString("") { it.text }
        val thinking = segments
            .filter { it.type == ChatSegment.Type.THINKING }
            .joinToString("\n\n") { it.text }

        return ChatStreamChunk(answer = answer, thinking = thinking, segments = segments)
    }
}
