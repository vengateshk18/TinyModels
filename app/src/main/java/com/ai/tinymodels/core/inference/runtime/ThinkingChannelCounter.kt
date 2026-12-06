package com.ai.tinymodels.core.inference.runtime

/**
 * Accounts for LiteRT-LM's thinking channel against the context budget.
 *
 * The channel arrives as a (cumulative) snapshot on every emission, not as a
 * delta, so only its growth may be counted — counting the snapshot each time
 * would inflate the gauge, and ignoring it entirely (the old behavior) left
 * reasoning tokens unaccounted and risked context overflow.
 */
object ThinkingChannelCounter {

    /** Characters of [currentLength] not yet counted from [previousLength]. */
    fun uncountedChars(previousLength: Int, currentLength: Int): Int =
        (currentLength - previousLength).coerceAtLeast(0)
}
