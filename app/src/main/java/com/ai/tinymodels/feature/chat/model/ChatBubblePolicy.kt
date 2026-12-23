package com.ai.tinymodels.feature.chat.model

/** A status line is optional. A direct answer renders without a reasoning affordance. */
enum class BubbleStatus { PREPARING, BROWSING, THINKING, RESPONDING, DETAILS, INTERRUPTED, NO_ANSWER }

data class ChatMessageContent(
    val thinking: String,
    val answer: String,
    val status: BubbleStatus? = null,
    /** Shown next to PREPARING while the model looks at a photo, which can take minutes. */
    val photoPercent: Int? = null
) {
    fun expandedText(expanded: Boolean): String? = thinking.takeIf { expanded && it.isNotBlank() }
}

object ChatBubblePolicy {
    /**
     * The generation preference is a request to the model, not evidence of reasoning.
     * Keep canonical answer and reasoning channels separate across streaming and Room
     * reloads. The global visibility switch also applies to stopped or empty replies.
     */
    fun content(
        message: UiChatMessage,
        showThinking: Boolean,
        activePhase: ReplyPhase? = null
    ): ChatMessageContent {
        val thinking = if (showThinking) message.thinking.trim() else ""
        val hasAnswer = message.text.isNotBlank()
        val status = when {
            message.isInterrupted -> BubbleStatus.INTERRUPTED
            !message.isStreaming && !hasAnswer -> BubbleStatus.NO_ANSWER
            !message.isStreaming -> null
            activePhase == ReplyPhase.SEARCHING -> BubbleStatus.BROWSING
            activePhase == ReplyPhase.PREPARING -> BubbleStatus.PREPARING
            activePhase == ReplyPhase.THINKING -> BubbleStatus.THINKING
            hasAnswer -> null
            activePhase == ReplyPhase.RESPONDING -> BubbleStatus.RESPONDING
            message.thinking.isNotBlank() -> BubbleStatus.THINKING
            else -> BubbleStatus.PREPARING
        }
        return ChatMessageContent(
            thinking = thinking,
            answer = message.text,
            status = status ?: BubbleStatus.DETAILS.takeIf { thinking.isNotEmpty() },
            photoPercent = message.photoPercent.takeIf { status == BubbleStatus.PREPARING }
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
