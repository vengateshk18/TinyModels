package com.ai.tinymodels.core.inference.tools

import com.ai.tinymodels.core.common.TinyLog
import com.google.ai.edge.litertlm.OpenApiTool
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * Exposes a [ChatTool] to LiteRT-LM's automatic tool calling, so both runtimes share one
 * declaration. LiteRT-LM calls [execute] synchronously on its own executor thread.
 */
class OpenApiChatTool(
    private val tool: ChatTool,
    private val maxResultChars: Int = PromptToolRunner.MAX_RESULT_CHARS,
) : OpenApiTool {
    override fun getToolDescriptionJsonString(): String = tool.spec.toJson().toString()

    override fun execute(paramsJsonString: String): String {
        val arguments = runCatching { JSONObject(paramsJsonString) }.getOrNull()?.let { json ->
            buildMap {
                for (key in json.keys()) {
                    val value = json.opt(key)
                    if (value != null && value != JSONObject.NULL) put(key, value.toString())
                }
            }
        }.orEmpty()
        val result = try {
            runBlocking { tool.run(arguments) }
        } catch (failure: Exception) {
            TinyLog.w(TAG, "Tool ${tool.spec.name} failed: ${failure.message}")
            "The tool failed: ${failure.message ?: failure.javaClass.simpleName}"
        }
        return if (result.length <= maxResultChars) result else result.take(maxResultChars) + " …"
    }

    private companion object {
        private const val TAG = "TinyModelsJourney"
    }
}
