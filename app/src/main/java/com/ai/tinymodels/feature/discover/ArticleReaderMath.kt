package com.ai.tinymodels.feature.discover

internal const val MIN_ARTICLE_SCALE = .85f
internal const val MAX_ARTICLE_SCALE = 1.45f

/** Share of the article read once the last visible block has been reached. */
internal fun articleProgress(firstVisible: Int, lastVisible: Int, total: Int): Float {
    if (total <= 0) return 0f
    return ((maxOf(firstVisible, lastVisible) + 1).toFloat() / total).coerceIn(0f, 1f)
}
