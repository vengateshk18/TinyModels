package com.ai.tinymodels.core.inference.tools

import org.json.JSONArray
import org.json.JSONObject

/** One text argument a tool accepts. Small models handle plain strings far better than typed schemas. */
data class ToolParameter(
    val name: String,
    val description: String,
    val required: Boolean = true
)

/** What the model is told about a tool. The same spec feeds LiteRT-LM and the GGUF prompt format. */
data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: List<ToolParameter>
)

/** A tool the model can call. [run] never throws for bad input; it explains the problem in text. */
interface ChatTool {
    val spec: ToolSpec
    suspend fun run(arguments: Map<String, String>): String
}

/** A parsed request from the model to run one tool. */
data class ToolCallRequest(val name: String, val arguments: Map<String, String>)

/** OpenAPI-style declaration, the shape LiteRT-LM's `OpenApiTool` expects. */
fun ToolSpec.toJson(): JSONObject {
    val properties = JSONObject()
    val required = JSONArray()
    parameters.forEach { parameter ->
        properties.put(
            parameter.name,
            JSONObject().put("type", "string").put("description", parameter.description)
        )
        if (parameter.required) required.put(parameter.name)
    }
    return JSONObject()
        .put("name", name)
        .put("description", description)
        .put(
            "parameters",
            JSONObject().put("type", "object").put("properties", properties).put("required", required)
        )
}
