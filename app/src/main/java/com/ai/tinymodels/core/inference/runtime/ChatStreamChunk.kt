package com.ai.tinymodels.core.inference.runtime

/**
 * Cumulative streaming snapshot of an assistant reply.
 *
 * [answer] is the user-visible reply text. [thinking] is the model's
 * reasoning text. [segments] preserves order when thinking and answer
 * interleave (some models emit multiple think/answer blocks).
 */
data class ChatStreamChunk(
    val answer: String = "",
    val thinking: String = "",
    val segments: List<ChatSegment> = emptyList(),
    /** How much of a photo has been read, while the model looks at it before answering. */
    val photoPercent: Int? = null
) {
    companion object {
        val EMPTY = ChatStreamChunk()

        fun fromAnswer(text: String): ChatStreamChunk = ChatStreamChunk(
            answer = text,
            segments = if (text.isEmpty()) emptyList()
            else listOf(ChatSegment(ChatSegment.Type.ANSWER, text))
        )
    }
}
