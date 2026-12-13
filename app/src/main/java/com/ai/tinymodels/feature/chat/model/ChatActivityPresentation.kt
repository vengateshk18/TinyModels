package com.ai.tinymodels.feature.chat.model

import java.net.URI

/** Never echo raw URLs (paths, query parameters, credentials) in the timeline. */
internal fun timelineDomains(urls: List<String>): List<String> = urls.mapNotNull { value ->
    val uri = runCatching { URI(value) }.getOrNull() ?: return@mapNotNull null
    if (uri.rawUserInfo != null ||
        !(uri.scheme.equals("http", ignoreCase = true) || uri.scheme.equals("https", ignoreCase = true))
    ) return@mapNotNull null
    uri.host?.lowercase()?.removePrefix("www.")?.trimEnd('.')?.takeIf { it.isNotBlank() }
}.distinct()

internal fun activityElapsedMs(startedAtNanos: Long, durationMs: Long?, nowNanos: Long): Long =
    durationMs ?: ((nowNanos - startedAtNanos) / 1_000_000L).coerceAtLeast(0L)

internal data class ActivityTiming(val totalMs: Long, val thinkingMs: Long?)

/** Time before the first reasoning event is preparation, not assumed model thinking. */
internal fun ReplyTimeline.timing(nowNanos: Long): ActivityTiming {
    val last = steps.lastOrNull() ?: return ActivityTiming(0, null)
    val totalMs = activityElapsedMs(startedAtNanos, null, last.startedAtNanos) +
        activityElapsedMs(last.startedAtNanos, last.durationMs, nowNanos)
    var thinkingMs: Long? = null
    for (step in steps) {
        if (step.phase == ReplyPhase.THINKING) {
            thinkingMs = (thinkingMs ?: 0L) + activityElapsedMs(step.startedAtNanos, step.durationMs, nowNanos)
        }
    }
    return ActivityTiming(totalMs, thinkingMs)
}
