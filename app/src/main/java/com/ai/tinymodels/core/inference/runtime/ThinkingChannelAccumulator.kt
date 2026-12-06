package com.ai.tinymodels.core.inference.runtime

/**
 * Keeps the accumulated LiteRT-LM thinking channel across stream emissions.
 *
 * The channel arrives as a cumulative snapshot, but some emissions carry no
 * channel at all (notably once the answer starts). Replacing the accumulated
 * reasoning with each raw snapshot wiped it mid-stream, which left the bubble
 * blank and lost the reasoning on stop.
 */
object ThinkingChannelAccumulator {

    /** Returns the reasoning to keep for this emission. */
    fun next(previous: String, snapshot: String): String {
        val current = snapshot.trim()
        if (current.isEmpty()) return previous
        return if (current.length >= previous.length) current else previous
    }
}
