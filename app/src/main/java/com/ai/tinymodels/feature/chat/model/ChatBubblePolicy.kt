package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.core.inference.runtime.ChatSegment

/** How an assistant block is drawn. */
enum class ChatBlockStyle {
    /** Plain text on the surface, no card (model reasoning). */
    THINKING_PLAIN,

    /** Card holding the visible answer. */
    ANSWER_CARD
}

/** The two joined assistant blocks the UI renders. */
data class ChatMessageContent(
    val thinking: String,
    val answer: String
)

object ChatBubblePolicy {
    fun initialStyle(modelThinking: Boolean): ChatBlockStyle =
        if (modelThinking) ChatBlockStyle.THINKING_PLAIN else ChatBlockStyle.ANSWER_CARD

    fun content(
        message: UiChatMessage,
        showThinking: Boolean,
        modelThinking: Boolean = false
    ): ChatMessageContent {
        // Answer-only mode: the whole reply is the answer. Any thinking a model
        // emits despite the setting never pushes the answer out of its card.
        if (!modelThinking) {
            return ChatMessageContent(thinking = "", answer = message.text)
        }

        val segments = message.segments
        if (segments.isEmpty()) {
            // A partial/legacy chunk can carry thinking without segments.
            if (message.thinking.isNotBlank()) {
                return ChatMessageContent(
                    thinking = if (showThinking) message.thinking else "",
                    answer = message.text
                )
            }
            return provisionalThinking(message, showThinking)
        }

        val firstThinking = segments.indexOfFirst { it.type == ChatSegment.Type.THINKING }
        if (firstThinking < 0) {
            // No thinking marker yet. While streaming, keep the text in the
            // thinking block instead of flashing it into an answer card.
            return provisionalThinking(message, showThinking)
        }

        // Any answer text that arrived before the first thinking marker is
        // preamble/reasoning, not the final answer. Fold it into thinking.
        val preamble = segments
            .take(firstThinking)
            .filter { it.type == ChatSegment.Type.ANSWER }
            .joinToString("") { it.text }
            .trim()

        val thinking = segments
            .drop(firstThinking)
            .filter { it.type == ChatSegment.Type.THINKING }
            .joinToString("\n\n") { it.text }
            .trim()

        val answer = segments
            .drop(firstThinking + 1)
            .filter { it.type == ChatSegment.Type.ANSWER }
            .joinToString("") { it.text }

        val allThinking = listOf(preamble, thinking)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

        return ChatMessageContent(
            thinking = if (showThinking) allThinking else "",
            answer = answer
        )
    }

    private fun provisionalThinking(
        message: UiChatMessage,
        showThinking: Boolean
    ): ChatMessageContent {
        if (message.isStreaming) {
            return ChatMessageContent(
                thinking = if (showThinking) message.text else "",
                answer = ""
            )
        }
        // The stream ended without any thinking marker: the model answered
        // directly, so the finished text belongs in the answer card.
        return ChatMessageContent(thinking = "", answer = message.text)
    }
}

object ChatLayoutPolicy {
    /** Below this width the chat column fills the available width. */
    const val TABLET_MIN_WIDTH_DP = 600

    /** Above this width the chat column is centered at a readable size. */
    const val MAX_CONTENT_WIDTH_DP = 840

    /** Width to cap the chat column at, or null to fill the screen. */
    fun contentWidthDp(screenWidthDp: Int): Int? =
        if (screenWidthDp >= TABLET_MIN_WIDTH_DP && screenWidthDp > MAX_CONTENT_WIDTH_DP) {
            MAX_CONTENT_WIDTH_DP
        } else {
            null
        }
}
