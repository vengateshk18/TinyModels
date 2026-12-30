package com.ai.tinymodels.feature.models.downloaded

import com.ai.tinymodels.domain.model.SavedReply
import com.ai.tinymodels.feature.chat.model.ReplyActivityCodec
import com.ai.tinymodels.feature.chat.model.ReplyPhase

private const val SHORTEST_MS = 1_000L

/**
 * What the saved chats tell about each model. The speed comes from the last reply of every chat: only the time it
 * was thinking or writing counts, not loading the model or reading the question. Tokens are estimated from the text.
 */
internal fun textModelUse(replies: List<SavedReply>): Map<String, ModelUse> = replies.groupBy { it.modelId }.mapValues { (_, chats) ->
    var tokens = 0L
    var writing = 0L
    for (chat in chats) {
        val steps = ReplyActivityCodec.decode(chat.activity)?.steps ?: continue
        // Text written before a tool call is not kept, so these would look slower than they were.
        if (chat.tokens <= 0 || steps.any { it.phase == ReplyPhase.USING_TOOL || it.phase == ReplyPhase.SEARCHING }) continue
        tokens += chat.tokens
        writing += steps.filter { it.phase == ReplyPhase.THINKING || it.phase == ReplyPhase.RESPONDING }.sumOf { it.durationMs ?: 0 }
    }
    ModelUse(chats.maxOf { it.usedAt }, chats.size, if (writing >= SHORTEST_MS) tokens * 1000f / writing else null)
}
