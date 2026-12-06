package com.ai.tinymodels.core.inference.runtime

/** An ordered piece of an assistant reply: either model thinking or the visible answer. */
data class ChatSegment(
    val type: Type,
    val text: String
) {
    enum class Type { THINKING, ANSWER }
}
