package com.ai.tinymodels.core.inference.tools

import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.inference.runtime.ChatSegment
import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.core.inference.tools.PromptToolProtocol.Scan
import kotlinx.coroutines.CancellationException

/** A message added after the saved transcript while a tool exchange is running. */
data class PromptMessage(val role: Role, val content: String) {
    enum class Role { USER, ASSISTANT }
}

/**
 * Runs one user turn with prompt-format tool calling: generate, spot a call, stop the
 * model, run the tool, hand back the result, and generate again — at most
 * [maxToolCalls] times. Tools run between rounds, never while the model is decoding.
 */
class PromptToolRunner(
    private val tools: List<ChatTool>,
    private val maxToolCalls: Int = MAX_TOOL_CALLS,
    private val maxResultChars: Int = MAX_RESULT_CHARS,
) {
    /**
     * One model round over the saved transcript plus [extra]. [onText] receives the
     * round's cumulative raw output and returns true when the model should stop.
     * Returns the raw output up to that point.
     */
    fun interface Round {
        suspend fun generate(extra: List<PromptMessage>, onText: (String) -> Boolean): String
    }

    private val names = tools.map { it.spec.name }.toSet()

    suspend fun run(
        round: Round,
        parse: (String) -> ChatStreamChunk,
        emit: (ChatStreamChunk) -> Unit
    ): ChatStreamChunk {
        val extra = mutableListOf<PromptMessage>()
        val earlierThinking = StringBuilder()
        var calls = 0
        while (true) {
            var found: Scan? = null
            val raw = round.generate(extra.toList()) { text ->
                val chunk = parse(text)
                when (val scan = PromptToolProtocol.scan(chunk.answer, names, finished = false)) {
                    is Scan.Text -> emit(present(chunk, scan.visible, earlierThinking))
                    Scan.Pending -> emit(present(chunk, "", earlierThinking))
                    is Scan.Call, is Scan.Invalid -> {
                        found = scan
                        emit(present(chunk, "", earlierThinking))
                    }
                }
                found != null
            }
            val chunk = parse(raw)
            val scan = found ?: PromptToolProtocol.scan(chunk.answer, names, finished = true)
            if (scan is Scan.Text || scan == Scan.Pending || calls >= maxToolCalls) {
                // Past the limit a further call is dropped rather than shown as markup.
                val visible = (scan as? Scan.Text)?.visible.orEmpty()
                return present(chunk, visible, earlierThinking).also(emit)
            }
            calls++
            when (scan) {
                is Scan.Call -> {
                    extra += PromptMessage(PromptMessage.Role.ASSISTANT, PromptToolProtocol.callText(scan.request))
                    extra += PromptMessage(PromptMessage.Role.USER, withLimit(PromptToolProtocol.resultMessage(scan.request.name, runTool(tools, scan.request, maxResultChars)), calls))
                }
                is Scan.Invalid -> {
                    TinyLog.w(TAG, "Prompt tool call rejected: ${scan.reason}")
                    extra += PromptMessage(PromptMessage.Role.ASSISTANT, chunk.answer.trim())
                    extra += PromptMessage(PromptMessage.Role.USER, withLimit(PromptToolProtocol.errorMessage(scan.reason), calls))
                }
                else -> Unit
            }
            if (chunk.thinking.isNotBlank()) earlierThinking.append(chunk.thinking.trim()).append("\n\n")
        }
    }

    private fun withLimit(message: String, calls: Int): String =
        if (calls < maxToolCalls) message
        else "$message\n$TOOL_LIMIT_REACHED"

    private fun present(chunk: ChatStreamChunk, visible: String, earlier: CharSequence): ChatStreamChunk {
        if (earlier.isEmpty() && visible == chunk.answer) return chunk
        val thinking = (earlier.toString() + chunk.thinking).trim()
        val segments = buildList {
            if (thinking.isNotEmpty()) add(ChatSegment(ChatSegment.Type.THINKING, thinking))
            if (visible.isNotEmpty()) add(ChatSegment(ChatSegment.Type.ANSWER, visible))
        }
        return ChatStreamChunk(answer = visible, thinking = thinking, segments = segments)
    }

    companion object {
        const val MAX_TOOL_CALLS = 3
        /** About 400 tokens: enough for a result, small enough for a 2K context. */
        const val MAX_RESULT_CHARS = 1_600
    }
}

private const val TAG = "TinyModelsJourney"

/** Added to the last tool result a model may get in one turn. */
internal const val TOOL_LIMIT_REACHED = "You have used all your tool calls. Answer the user now without calling a tool."

/** Runs one call and returns text for the model. Every problem is explained in that text. */
internal suspend fun runTool(tools: List<ChatTool>, request: ToolCallRequest, maxResultChars: Int): String {
    val tool = tools.firstOrNull { it.spec.name == request.name }
        ?: return "There is no tool named ${request.name}. Available: ${tools.joinToString { it.spec.name }}"
    val result = try {
        tool.run(request.arguments)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        TinyLog.w(TAG, "Tool ${request.name} failed: ${failure.message}")
        "The tool failed: ${failure.message ?: failure.javaClass.simpleName}"
    }
    TinyLog.i(TAG, "Tool ${request.name} returned ${result.length} chars")
    return if (result.length <= maxResultChars) result else result.take(maxResultChars) + " …"
}
