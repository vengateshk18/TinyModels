package com.ai.tinymodels.core.inference.tools

import org.json.JSONObject

/**
 * Tool calling for runtimes without a native tool API (GGUF / llama.cpp).
 *
 * The model is told about the tools in its system prompt and asked to answer with
 * `<tool_call>{"name": …, "arguments": {…}}</tool_call>` — the Hermes format that Qwen,
 * many Llama fine-tunes and most small instruct models already know. [scan] reads the
 * streaming answer and decides what is safe to show while a call might be forming.
 */
object PromptToolProtocol {
    const val OPEN = "<tool_call>"
    const val CLOSE = "</tool_call>"

    sealed interface Scan {
        /** Ordinary answer text; [visible] may leave out a half-written opening tag. */
        data class Text(val visible: String) : Scan
        /** A tool call may be forming; show nothing from this round yet. */
        data object Pending : Scan
        data class Call(val request: ToolCallRequest) : Scan
        /** The model tried to call a tool but the call cannot run. */
        data class Invalid(val reason: String) : Scan
    }

    fun instructions(tools: List<ToolSpec>): String = buildString {
        appendLine("# Tools")
        appendLine("You can call these tools. To call one, reply with only this, on one line, and nothing else:")
        appendLine("""$OPEN{"name": "TOOL_NAME", "arguments": {"ARGUMENT": "VALUE"}}$CLOSE""")
        appendLine("The result comes back in the next message. Then answer the user in plain words.")
        appendLine("Call a tool only when it helps. Never make up a tool result.")
        appendLine()
        tools.forEach { tool ->
            appendLine("- ${tool.name}(${tool.parameters.joinToString { it.name }}): ${tool.description}")
            tool.parameters.forEach { parameter -> appendLine("  - ${parameter.name}: ${parameter.description}") }
        }
    }.trimEnd()

    fun scan(answer: String, toolNames: Set<String>, finished: Boolean): Scan {
        val openAt = answer.indexOf(OPEN)
        if (openAt >= 0) {
            val body = answer.substring(openAt + OPEN.length)
            val closeAt = body.indexOf(CLOSE)
            val json = when {
                closeAt >= 0 -> body.substring(0, closeAt)
                finished -> body
                else -> return Scan.Pending
            }
            return readCall(json, toolNames, strict = true) ?: Scan.Invalid(NOT_JSON)
        }
        if (!finished) {
            val partial = partialOpenLength(answer)
            if (partial > 0) {
                val before = answer.substring(0, answer.length - partial)
                return if (before.isBlank()) Scan.Pending else Scan.Text(before)
            }
            if (answer.isBlank()) return Scan.Pending
        }
        var candidate = answer.trim()
        if (candidate.startsWith(FENCE)) {
            if ('\n' !in candidate) return if (finished) Scan.Text(answer) else Scan.Pending
            candidate = stripFence(candidate)
        }
        if (!candidate.startsWith("{")) return Scan.Text(answer)
        val objectText = firstJsonObject(candidate) ?: return if (finished) Scan.Text(answer) else Scan.Pending
        return readCall(objectText, toolNames, strict = false) ?: Scan.Text(answer)
    }

    /** The canonical form of a call, used when replaying the exchange to the model. */
    fun callText(request: ToolCallRequest): String {
        val json = JSONObject()
            .put("name", request.name)
            .put("arguments", JSONObject(request.arguments as Map<*, *>))
        return "$OPEN$json$CLOSE"
    }

    fun resultMessage(name: String, result: String): String =
        "<tool_result name=\"$name\">\n${result.trim()}\n</tool_result>\n" +
            "Use this result to answer my previous message."

    fun errorMessage(reason: String): String =
        "<tool_result name=\"error\">\n$reason\n</tool_result>\n" +
            "Fix the tool call, or answer my previous message without a tool."

    /**
     * [strict] is true inside `<tool_call>` tags, where any problem is reported to the model.
     * Bare JSON is only a call when it names a known tool; otherwise it is an ordinary answer.
     */
    private fun readCall(json: String, toolNames: Set<String>, strict: Boolean): Scan? {
        fun invalid(reason: String): Scan? = if (strict) Scan.Invalid(reason) else null
        val objectText = firstJsonObject(stripFence(json.trim())) ?: return invalid(NOT_JSON)
        val root = runCatching { JSONObject(objectText) }.getOrNull() ?: return invalid(NOT_JSON)
        val call = root.optJSONObject("tool_call") ?: root.optJSONObject("function") ?: root
        val name = call.optString("name", "").trim()
        if (name.isEmpty()) return invalid("The tool call has no \"name\".")
        if (name !in toolNames) {
            return invalid("There is no tool named \"$name\". Available tools: ${toolNames.sorted().joinToString()}.")
        }
        val arguments = when (val raw = call.opt("arguments") ?: call.opt("parameters")) {
            null, JSONObject.NULL -> emptyMap()
            is JSONObject -> raw.toTextMap()
            is String -> if (raw.isBlank()) emptyMap() else {
                runCatching { JSONObject(raw).toTextMap() }.getOrNull()
                    ?: return invalid("The \"arguments\" of $name are not a JSON object.")
            }
            else -> return invalid("The \"arguments\" of $name are not a JSON object.")
        }
        return Scan.Call(ToolCallRequest(name, arguments))
    }

    private fun JSONObject.toTextMap(): Map<String, String> = buildMap {
        for (key in keys()) {
            val value = opt(key)
            if (value != null && value != JSONObject.NULL) put(key, value.toString())
        }
    }

    /** Length of the longest suffix of [text] that could be the start of [OPEN]. */
    private fun partialOpenLength(text: String): Int {
        for (length in minOf(text.length, OPEN.length - 1) downTo 1) {
            if (OPEN.startsWith(text.substring(text.length - length))) return length
        }
        return 0
    }

    private fun stripFence(text: String): String {
        if (!text.startsWith(FENCE)) return text
        val body = text.substringAfter('\n', "")
        return body.trim().removeSuffix(FENCE).trim()
    }

    /** The first balanced `{…}` in [text], respecting strings, or null while it is still open. */
    private fun firstJsonObject(text: String): String? {
        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (index in start until text.length) {
            val char = text[index]
            when {
                escaped -> escaped = false
                inString && char == '\\' -> escaped = true
                char == '"' -> inString = !inString
                inString -> Unit
                char == '{' -> depth++
                char == '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, index + 1)
                }
            }
        }
        return null
    }

    private const val FENCE = "```"
    private const val NOT_JSON = "The tool call is not valid JSON."
}
