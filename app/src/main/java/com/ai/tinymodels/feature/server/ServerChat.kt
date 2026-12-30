package com.ai.tinymodels.feature.server

import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.ToolParameter
import com.ai.tinymodels.core.inference.tools.ToolSpec
import com.ai.tinymodels.feature.server.api.ChatSink
import com.ai.tinymodels.feature.server.api.ClientTool
import com.ai.tinymodels.feature.server.api.CompletionFinish
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.takeWhile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Models fill in tools with plain text. The client gets the types it asked for, or the text when it does not fit. */
internal fun clientArguments(tool: ClientTool, given: Map<String, String>): JSONObject = JSONObject().apply {
    for ((name, value) in given) put(name, typed(value, tool.parameters.firstOrNull { it.name == name }?.type) ?: value)
}

private fun typed(value: String, type: String?): Any? = try {
    when (type) {
        "integer" -> value.trim().toLongOrNull()
        "number" -> value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
        "boolean" -> value.trim().lowercase().toBooleanStrictOrNull()
        "array" -> JSONArray(value)
        "object" -> JSONObject(value)
        else -> null
    }
} catch (_: JSONException) {
    null
}

/** The app never runs a client's tool. The first call the model makes is handed over and ends the reply. */
private class HandedOverTool(private val tool: ClientTool, private val call: AtomicReference<Pair<ClientTool, Map<String, String>>?>) : ChatTool {
    override val spec = ToolSpec(tool.name, tool.description, tool.parameters.map { ToolParameter(it.name, it.description, it.required) })
    override suspend fun run(arguments: Map<String, String>): String {
        call.compareAndSet(null, tool to arguments)
        return "The result follows in the next message."
    }
}

/** Passes one reply on to the client: text, thinking when asked for, and at most one tool call. */
internal suspend fun answerClient(
    tools: List<ClientTool>, thinking: Boolean, sink: ChatSink, reply: (List<ChatTool>) -> Flow<ChatStreamChunk>
): CompletionFinish {
    val call = AtomicReference<Pair<ClientTool, Map<String, String>>?>(null)
    var sent = ""
    var thought = ""
    reply(tools.map { HandedOverTool(it, call) }).takeWhile { call.get() == null }.collect { piece ->
        if (thinking) serverDelta(thought, piece.thinking).takeIf { it.isNotEmpty() }?.let { sink.thinking(it); thought += it }
        serverDelta(sent, piece.answer).takeIf { it.isNotEmpty() }?.let { sink(it); sent += it }
    }
    val (tool, arguments) = call.get() ?: return CompletionFinish.STOP
    sink.tool(tool.name, clientArguments(tool, arguments))
    return CompletionFinish.TOOL_CALLS
}
