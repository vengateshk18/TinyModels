package com.ai.tinymodels.feature.chat.model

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

    /**
     * Splits a message into the thinking block and the answer card.
     *
     * This reads the canonical [UiChatMessage.thinking] / [UiChatMessage.text]
     * fields — the same values that are persisted — instead of re-deriving the
     * split from the raw segments. Re-deriving was how a reply's preamble could
     * render in the thinking block live and in the answer card after a reload.
     */
    fun content(
        message: UiChatMessage,
        showThinking: Boolean,
        modelThinking: Boolean = false
    ): ChatMessageContent {
        val reasoning = message.thinking.trim()
        val answer = message.text

        if (!modelThinking) {
            // Answer-only mode hides reasoning. But a message with no answer
            // (stopped or failed mid-reasoning) must still show the text the
            // model produced: an empty, uncopyable bubble is worse.
            return ChatMessageContent(
                thinking = if (answer.isBlank()) reasoning else "",
                answer = answer
            )
        }

        if (reasoning.isEmpty()) {
            // No reasoning marker yet. While streaming, keep the text in the
            // thinking block so a reasoning model's pre-marker output never
            // flashes into the answer card before its block opens. Once the
            // stream ends it belongs in the card.
            return if (message.isStreaming) {
                ChatMessageContent(
                    thinking = if (showThinking) answer else "",
                    answer = ""
                )
            } else {
                ChatMessageContent(thinking = "", answer = answer)
            }
        }

        return ChatMessageContent(
            // Reasoning stays hidden on request, except when hiding it would
            // leave the message completely empty.
            thinking = if (showThinking || answer.isBlank()) reasoning else "",
            answer = answer
        )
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
