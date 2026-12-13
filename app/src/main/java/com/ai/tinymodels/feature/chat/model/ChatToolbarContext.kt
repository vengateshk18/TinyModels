package com.ai.tinymodels.feature.chat.model

import kotlin.math.roundToInt

internal enum class ChatToolbarTone { NORMAL, NEAR_LIMIT, AT_LIMIT }

internal data class ChatToolbarContext(
    val percent: Int,
    val fraction: Float,
    val tone: ChatToolbarTone
)

/** A compact, honest summary for the toolbar; the sheet holds the detailed estimate. */
internal fun chatToolbarContext(used: Int, limit: Int): ChatToolbarContext? {
    if (limit <= 0 || used < 0) return null
    val fraction = (used.toFloat() / limit).coerceIn(0f, 1f)
    val tone = when {
        used.toLong() * 10 >= limit.toLong() * 9 -> ChatToolbarTone.AT_LIMIT
        used.toLong() * 5 >= limit.toLong() * 4 -> ChatToolbarTone.NEAR_LIMIT
        else -> ChatToolbarTone.NORMAL
    }
    return ChatToolbarContext((fraction * 100f).roundToInt(), fraction, tone)
}
