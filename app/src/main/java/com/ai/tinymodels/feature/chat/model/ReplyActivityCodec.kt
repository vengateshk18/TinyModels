package com.ai.tinymodels.feature.chat.model

import com.ai.tinymodels.domain.model.WebSearchResult
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

/** A terminal snapshot, never a replayable clock, prompt, answer or reasoning trace. */
internal object ReplyActivityCodec {
    private const val VERSION = 1
    private const val MAX_STEPS = 512
    private const val MAX_MS = 7L * 24 * 60 * 60 * 1000
    private val urlInQuery = Regex("""(?i)https?://[^\s]+""")
    private val webToolNames = setOf("web_search", "open_page")

    fun encode(timeline: ReplyTimeline?): String? {
        if (timeline == null || timeline.outcome == ReplyOutcome.RUNNING ||
            timeline.steps.size !in 1..MAX_STEPS
        ) return null
        return try {
            val steps = JSONArray()
            for (step in timeline.steps) {
                val elapsed = (step.startedAtNanos - timeline.startedAtNanos) / 1_000_000L
                val duration = step.durationMs ?: return null
                if (elapsed !in 0..MAX_MS || duration !in 0..MAX_MS) return null
                val row = JSONObject()
                    .put("phase", step.phase.name)
                    .put("offsetMs", elapsed)
                    .put("durationMs", duration)
                if (step.phase == ReplyPhase.PREPARING) step.preparation?.let { row.put("preparation", it.name) }
                if (step.phase == ReplyPhase.SEARCHING) {
                    step.toolName?.takeIf { it in webToolNames }?.let { row.put("tool", it) }
                    step.searchOutcome?.let { row.put("status", it.name) }
                    step.query?.let { query ->
                        row.put("query", urlInQuery.replace(query) { origin(it.value) ?: "…" })
                    }
                    // Keep page attempts distinct even if an unsafe URL has no displayable host.
                    step.requestedUrl?.let { row.put("page", origin(it).orEmpty()) }
                    row.put("results", JSONArray(step.results.mapNotNull { origin(it.url) }.distinct()))
                    row.put("read", JSONArray(step.openedUrls.mapNotNull(::origin).distinct()))
                }
                if (step.phase == ReplyPhase.USING_TOOL) {
                    step.toolName?.takeIf { ReplyInputs.TOOL_NAME.matches(it) }?.let { row.put("tool", it) }
                }
                steps.put(row)
            }
            JSONObject().put("v", VERSION).put("outcome", timeline.outcome.name)
                .put("steps", steps).apply {
                    timeline.inputs?.bounded()?.let { put("inputs", it.toJson()) }
                }.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun decode(json: String?): ReplyTimeline? {
        if (json.isNullOrBlank()) return null
        return try {
            val root = JSONObject(json)
            if (root.getInt("v") != VERSION) return null
            val outcome = ReplyOutcome.valueOf(root.getString("outcome"))
            if (outcome == ReplyOutcome.RUNNING) return null
            val rows = root.getJSONArray("steps")
            if (rows.length() !in 1..MAX_STEPS) return null
            var endMs = 0L
            val steps = List(rows.length()) { i ->
                val row = rows.getJSONObject(i)
                val phase = ReplyPhase.valueOf(row.getString("phase"))
                val offset = row.getLong("offsetMs")
                val duration = row.getLong("durationMs")
                require(offset in 0..MAX_MS && duration in 0..MAX_MS)
                // Rounding adjacent intervals to milliseconds can leave a 1 ms gap.
                require(if (i == 0) offset == 0L else offset - endMs in 0L..1L)
                endMs = offset + duration
                val step = ReplyStep(phase, offset * 1_000_000L, duration)
                if (phase == ReplyPhase.PREPARING) return@List step.copy(
                    preparation = ReplyPreparation.entries.firstOrNull { it.name == row.optString("preparation") }
                )
                if (phase == ReplyPhase.USING_TOOL) return@List step.copy(
                    toolName = row.optString("tool").takeIf { ReplyInputs.TOOL_NAME.matches(it) }
                )
                if (phase != ReplyPhase.SEARCHING) step else step.copy(
                    toolName = row.optString("tool").takeIf { it in webToolNames },
                    query = if (row.has("query")) row.getString("query") else null,
                    results = row.origins("results").map { WebSearchResult("", it, "") },
                    openedUrls = row.origins("read"),
                    searchOutcome = if (row.has("status")) SearchOutcome.valueOf(row.getString("status")) else null,
                    requestedUrl = if (row.has("page")) origin(row.getString("page")).orEmpty() else null
                )
            }
            ReplyTimeline(0L, steps, outcome, root.optJSONObject("inputs")?.toReplyInputs())
        } catch (_: Exception) {
            null
        }
    }

    private fun ReplyInputs.toJson() = JSONObject()
        .put("skills", JSONArray(skills))
        .put("availableTools", JSONArray(availableTools))
        .put("photoCount", photoCount)
        .put("hasSummary", hasSummary)
        .put("hasCustomInstructions", hasCustomInstructions)
        .put("webSourceCount", webSourceCount)
        .put("documents", JSONArray(documents))

    private fun JSONObject.toReplyInputs() = ReplyInputs(
        skills = labels("skills"),
        availableTools = labels("availableTools"),
        photoCount = count("photoCount"),
        hasSummary = opt("hasSummary") == true,
        hasCustomInstructions = opt("hasCustomInstructions") == true,
        webSourceCount = count("webSourceCount"),
        documents = labels("documents")
    ).bounded()

    private fun JSONObject.labels(key: String): List<String> {
        val items = optJSONArray(key) ?: return emptyList()
        return (0 until minOf(items.length(), ReplyInputs.MAX_LABELS)).mapNotNull { items.opt(it) as? String }
    }

    private fun JSONObject.count(key: String): Int = when (val value = opt(key)) {
        is Int -> value.coerceIn(0, ReplyInputs.MAX_COUNT)
        is Long -> value.coerceIn(0L, ReplyInputs.MAX_COUNT.toLong()).toInt()
        else -> 0
    }

    private fun JSONObject.origins(key: String): List<String> {
        val values = getJSONArray(key)
        return List(values.length()) { values.getString(it) }.mapNotNull(::origin)
    }

    /** The sheet shows hosts, not paths, URLs with credentials, fragments, or search tokens. */
    private fun origin(value: String): String? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme !in listOf("http", "https") || uri.rawUserInfo != null) return null
        return "$scheme://${uri.host?.lowercase() ?: return null}"
    }
}
