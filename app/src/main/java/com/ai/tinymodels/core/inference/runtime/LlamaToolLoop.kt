package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.TOOL_LIMIT_REACHED
import com.ai.tinymodels.core.inference.tools.ToolCallRequest
import com.ai.tinymodels.core.inference.tools.runTool

/** One message in a prompt. [toolCalls] belong to the assistant, [toolCallId] to a tool's result. */
internal data class LlamaMessage(
    val role: String,
    val content: String,
    val toolCalls: List<Pair<String, ToolCallRequest>> = emptyList(),
    val toolCallId: String? = null,
    val photos: List<String> = emptyList()
)

/**
 * Runs one user turn for a model whose own template supports tools: generate, run what it asked
 * for, show it the results, and generate again, at most [maxToolCalls] times.
 */
internal class LlamaToolLoop(
    private val tools: List<ChatTool>,
    private val maxToolCalls: Int,
    private val maxResultChars: Int
) {
    suspend fun run(
        generate: suspend (extra: List<LlamaMessage>, onText: (ChatStreamChunk) -> Boolean) -> LlamaReply,
        emit: (ChatStreamChunk) -> Unit
    ) {
        val extra = mutableListOf<LlamaMessage>()
        var earlierThinking = ""
        var used = 0
        fun show(chunk: ChatStreamChunk) =
            emit(if (earlierThinking.isEmpty()) chunk else LlamaReply.chunk(chunk.answer, (earlierThinking + chunk.thinking).trim()))

        while (true) {
            val reply = generate(extra.toList()) { show(it); true }
            if (reply.toolCalls.isEmpty() || used >= maxToolCalls) {
                show(reply.chunk)
                return
            }
            val calls = reply.toolCalls.take(maxToolCalls - used).mapIndexed { index, call -> "call_${used + index + 1}" to call }
            used += calls.size
            extra += LlamaMessage("assistant", reply.chunk.answer, toolCalls = calls)
            calls.forEachIndexed { index, (id, call) ->
                val result = runTool(tools, call, maxResultChars)
                val last = used >= maxToolCalls && index == calls.lastIndex
                extra += LlamaMessage("tool", if (last) "$result\n$TOOL_LIMIT_REACHED" else result, toolCallId = id)
            }
            if (reply.chunk.thinking.isNotBlank()) earlierThinking += reply.chunk.thinking.trim() + "\n\n"
        }
    }
}
