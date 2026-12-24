package com.ai.tinymodels.feature.server.api

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

internal data class ChatMessage(val role: String, val content: String)

internal data class ChatRequest(
    val messages: List<ChatMessage>,
    val maxTokens: Int?,
    val temperature: Float?,
    val topP: Float?,
    val modelId: String = "",
)

internal enum class CompletionFinish { STOP, LENGTH }

internal class ChatInputException(message: String) : IllegalArgumentException(message)

internal class ApiError(
    val status: Int,
    private val code: String,
    override val message: String,
) : Exception(message) {
    fun json(): JSONObject {
        val type = when (status) {
            401 -> "authentication_error"
            429 -> "rate_limit_error"
            in 500..599 -> "server_error"
            else -> "invalid_request_error"
        }
        return JSONObject().put(
            "error",
            JSONObject().put("type", type).put("message", message)
                .put("param", JSONObject.NULL).put("code", code),
        )
    }
}

internal fun invalid(message: String = "Invalid request."): Nothing =
    throw ApiError(400, "invalid_request", message)

internal fun unknownModel(): Nothing =
    throw ApiError(404, "model_not_found", "The requested model is not being shared.")

internal data class ChatCall(val request: ChatRequest, val stream: Boolean)

/** A deliberately small, text-only Chat Completions contract. Reject unimplemented options. */
internal object ChatCodec {
    private const val MAX_MESSAGES = 64
    private const val MAX_CHARACTERS = 16_384
    private val options = setOf(
        "model", "messages", "stream", "max_tokens", "max_completion_tokens", "temperature", "top_p", "n",
    )

    fun parse(text: String, modelId: String): ChatCall = parse(text, setOf(modelId))

    fun parse(text: String, modelIds: Set<String>): ChatCall {
        // JSONTokener descends recursively; bound nesting before parsing even tiny documents.
        checkDepth(text)
        val body = try {
            val tokener = JSONTokener(text)
            val value = tokener.nextValue() as? JSONObject ?: invalid("Expected a JSON object.")
            if (tokener.nextClean() != '\u0000') invalid("Unexpected data after JSON object.")
            value
        } catch (_: JSONException) {
            invalid("Malformed JSON.")
        }
        if (body.keys().asSequence().any { it !in options }) invalid("Unsupported chat parameter.")
        val model = body.opt("model") as? String ?: invalid("A model ID is required.")
        if (model !in modelIds) unknownModel()
        val stream = if (body.isNull("stream")) false else body.opt("stream") as? Boolean
            ?: invalid("stream must be a boolean.")
        if (!body.isNull("n") && (body.opt("n") as? Number)?.toDouble() != 1.0) {
            invalid("Only one completion per request is supported.")
        }
        if (!body.isNull("max_tokens") && !body.isNull("max_completion_tokens")) {
            invalid("Supply only one token limit.")
        }
        val maxTokens = (body.number("max_tokens", 1.0, 2048.0)
            ?: body.number("max_completion_tokens", 1.0, 2048.0))?.let {
            if (it % 1.0 != 0.0) invalid("The token limit must be an integer.")
            it.toInt()
        }
        val messages = body.optJSONArray("messages") ?: invalid("Expected a messages array.")
        val request = ChatRequest(
            modelId = model,
            messages = parseMessages(messages),
            maxTokens = maxTokens,
            temperature = body.number("temperature", 0.0, 2.0)?.toFloat(),
            topP = body.number("top_p", 0.0, 1.0)?.toFloat(),
        )
        return ChatCall(request, stream)
    }

    private fun JSONObject.number(name: String, min: Double, max: Double): Double? {
        if (isNull(name)) return null
        val number = (opt(name) as? Number)?.toDouble()
        if (number == null || number !in min..max) invalid("$name must be between $min and $max.")
        return number
    }

    private fun parseMessages(values: JSONArray): List<ChatMessage> {
        if (values.length() !in 1..MAX_MESSAGES) invalid("Expected 1 to $MAX_MESSAGES messages.")
        var next = "user"
        var length = 0
        val messages = List(values.length()) { index ->
            val item = values.optJSONObject(index) ?: invalid("Each message must be an object.")
            if (item.keys().asSequence().any { it != "role" && it != "content" }) {
                invalid("Only role and text content are supported in messages.")
            }
            val role = item.opt("role") as? String ?: invalid("Each message needs a role.")
            if (!(index == 0 && (role == "system" || role == "developer"))) {
                if (role != next) invalid("Alternate user and assistant messages after optional instructions.")
                next = if (role == "user") "assistant" else "user"
            }
            val raw = item.opt("content") ?: invalid("Each message needs text content.")
            val content = when (raw) {
                is String -> raw
                is JSONArray -> buildString {
                    for (i in 0 until raw.length()) {
                        val part = raw.optJSONObject(i)
                        if (part == null || part.opt("type") != "text") invalid("Only text input is supported.")
                        append(part.opt("text") as? String ?: invalid("Expected a text part."))
                    }
                }
                else -> invalid("Each message needs text content.")
            }
            if (content.isBlank() || '\u0000' in content) invalid("A message is empty or invalid.")
            length += content.length
            if (length > MAX_CHARACTERS) invalid("The prompt exceeds $MAX_CHARACTERS characters.")
            ChatMessage(role, content)
        }
        if (messages.last().role != "user") invalid("The last message must be from the user.")
        return messages
    }

    private fun checkDepth(text: String) {
        var depth = 0
        var quoted = false
        var escape = false
        for (c in text) {
            if (c == '\u0000') invalid()
            if (quoted) {
                if (!escape && c == '"') quoted = false
                escape = !escape && c == '\\'
            } else {
                when (c) {
                    '"' -> quoted = true
                    '[', '{' -> if (++depth > 12) invalid("JSON is nested too deeply.")
                    ']', '}' -> if (--depth < 0) invalid()
                    // Android's JSONTokener also accepts comments and single quotes.
                    '/', '#', '\'' -> invalid("Malformed JSON.")
                }
            }
        }
        if (quoted || depth != 0) invalid("Malformed JSON.")
    }
}

/** Every chunk from one answer shares its creation time and identifier. */
internal class ChatResponse(private val modelId: String) {
    private val id = "chatcmpl-" + UUID.randomUUID()
    private val created = System.currentTimeMillis() / 1000

    fun chunk(delta: JSONObject, finish: CompletionFinish? = null): JSONObject =
        response("chat.completion.chunk", "delta", delta, finish)

    fun complete(text: String, finish: CompletionFinish): JSONObject =
        response("chat.completion", "message", JSONObject().put("role", "assistant").put("content", text), finish)

    private fun response(type: String, field: String, value: JSONObject, finish: CompletionFinish?): JSONObject {
        val choice = JSONObject().put("index", 0).put(field, value)
            .put("finish_reason", finish?.name?.lowercase() ?: JSONObject.NULL)
        return JSONObject().put("id", id).put("object", type).put("created", created)
            .put("model", modelId).put("choices", JSONArray().put(choice))
    }
}
