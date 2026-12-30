package com.ai.tinymodels.feature.server.api

import okio.ByteString.Companion.decodeBase64
import okio.ByteString
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

internal data class ChatMessage(val role: String, val content: String, val photos: List<ByteString> = emptyList())

/** A function the client runs itself. Its arguments are only named and typed, which is all a small model follows. */
internal data class ClientTool(val name: String, val description: String, val parameters: List<ClientParameter>)
internal data class ClientParameter(val name: String, val description: String, val type: String, val required: Boolean)

internal data class ChatRequest(
    val messages: List<ChatMessage>,
    val maxTokens: Int?,
    val temperature: Float?,
    val topP: Float?,
    val modelId: String = "",
    val tools: List<ClientTool> = emptyList(),
    val thinking: Boolean = false,
)

internal enum class CompletionFinish { STOP, LENGTH, TOOL_CALLS }

/** Receives an answer piece by piece: visible text, reasoning, and calls of the client's own tools. */
internal abstract class ChatSink {
    abstract suspend operator fun invoke(text: String)
    open suspend fun thinking(text: String) = Unit
    open suspend fun tool(name: String, arguments: JSONObject) = Unit
}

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

/** A deliberately small Chat Completions contract. Options that are not implemented are refused, not ignored. */
internal object ChatCodec {
    private const val MAX_MESSAGES = 64
    private const val MAX_CHARACTERS = 16_384
    private const val MAX_PHOTOS = 4
    private const val MAX_PHOTO_BYTES = 6 * 1024 * 1024
    private const val MAX_TOOLS = 16
    private val toolName = Regex("[A-Za-z0-9_-]{1,64}")
    private val photoData = Regex("data:image/(?:png|jpeg|jpg|webp);base64,")
    private val options = setOf(
        "model", "messages", "stream", "max_tokens", "max_completion_tokens", "temperature", "top_p", "n",
        "tools", "tool_choice", "parallel_tool_calls", "reasoning_effort", "user",
    )

    fun parse(text: String, modelId: String): ChatCall = parse(text, setOf(modelId))

    /** One JSON object and nothing else. */
    fun body(text: String): JSONObject {
        // JSONTokener descends recursively; bound nesting before parsing even tiny documents.
        checkDepth(text)
        return try {
            val tokener = JSONTokener(text)
            val value = tokener.nextValue() as? JSONObject ?: invalid("Expected a JSON object.")
            if (tokener.nextClean() != '\u0000') invalid("Unexpected data after JSON object.")
            value
        } catch (_: JSONException) {
            invalid("Malformed JSON.")
        }
    }

    fun parse(text: String, modelIds: Set<String>): ChatCall {
        val body = body(text)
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
        val maxTokens = (number(body, "max_tokens", 1.0, 2048.0)
            ?: number(body, "max_completion_tokens", 1.0, 2048.0))?.let {
            if (it % 1.0 != 0.0) invalid("The token limit must be an integer.")
            it.toInt()
        }
        val messages = body.optJSONArray("messages") ?: invalid("Expected a messages array.")
        val request = ChatRequest(
            modelId = model,
            messages = parseMessages(messages),
            maxTokens = maxTokens,
            temperature = number(body, "temperature", 0.0, 2.0)?.toFloat(),
            topP = number(body, "top_p", 0.0, 1.0)?.toFloat(),
            tools = parseTools(body),
            thinking = when (if (body.isNull("reasoning_effort")) "none" else body.opt("reasoning_effort")) {
                "none", "minimal" -> false
                "low", "medium", "high" -> true
                else -> invalid("reasoning_effort must be none, minimal, low, medium or high.")
            },
        )
        return ChatCall(request, stream)
    }

    fun number(body: JSONObject, name: String, min: Double, max: Double): Double? {
        if (body.isNull(name)) return null
        val number = (body.opt(name) as? Number)?.toDouble()
        if (number == null || number !in min..max) invalid("$name must be between $min and $max.")
        return number
    }

    private fun parseTools(body: JSONObject): List<ClientTool> {
        val choice = if (body.isNull("tool_choice")) "auto" else body.opt("tool_choice")
        if (choice != "auto" && choice != "none") invalid("tool_choice must be auto or none.")
        if (body.isNull("tools")) return emptyList()
        val rows = body.optJSONArray("tools") ?: invalid("tools must be a list.")
        if (rows.length() !in 1..MAX_TOOLS) invalid("Send 1 to $MAX_TOOLS tools.")
        val tools = List(rows.length()) { index ->
            val item = rows.optJSONObject(index)?.takeIf { it.opt("type") == "function" }?.optJSONObject("function") ?: invalid("Only function tools are supported.")
            val name = item.opt("name") as? String
            if (name == null || !toolName.matches(name)) invalid("Each tool needs a simple name.")
            val schema = item.optJSONObject("parameters") ?: JSONObject()
            val fields = schema.optJSONObject("properties") ?: JSONObject()
            val required = schema.optJSONArray("required")?.let { list -> List(list.length()) { list.opt(it) } }.orEmpty()
            ClientTool(name, item.optString("description").take(500), fields.keys().asSequence().take(20).map { field ->
                val about = fields.optJSONObject(field) ?: JSONObject()
                val choices = about.optJSONArray("enum")?.let { list -> " One of: " + List(minOf(list.length(), 20)) { list.opt(it) }.joinToString() }.orEmpty()
                ClientParameter(field.take(64), (about.optString("description").take(200) + choices).trim(), about.opt("type") as? String ?: "string", field in required)
            }.toList())
        }
        if (tools.distinctBy { it.name }.size != tools.size) invalid("Tool names must differ.")
        return if (choice == "none") emptyList() else tools
    }

    /**
     * The engines know only a user and an assistant who take turns. A call becomes a line of the assistant, and
     * the results that follow it are told by the user.
     */
    private fun parseMessages(values: JSONArray): List<ChatMessage> {
        if (values.length() !in 1..MAX_MESSAGES) invalid("Expected 1 to $MAX_MESSAGES messages.")
        var length = 0
        var photos = 0
        val called = mutableMapOf<String, String>()
        val messages = mutableListOf<ChatMessage>()
        fun add(message: ChatMessage) {
            length += message.content.length
            if (length > MAX_CHARACTERS) invalid("The prompt exceeds $MAX_CHARACTERS characters.")
            photos += message.photos.size
            if (photos > MAX_PHOTOS) invalid("Send at most $MAX_PHOTOS photos.")
            messages += message
        }
        for (index in 0 until values.length()) {
            val item = values.optJSONObject(index) ?: invalid("Each message must be an object.")
            val role = item.opt("role") as? String ?: invalid("Each message needs a role.")
            val allowed = when (role) { "assistant" -> setOf("role", "content", "tool_calls", "reasoning_content", "refusal"); "tool" -> setOf("role", "content", "tool_call_id"); else -> setOf("role", "content") }
            if (item.keys().asSequence().any { it !in allowed }) invalid("A message has an unsupported field.")
            val last = messages.lastOrNull()?.role?.takeIf { it == "user" || it == "assistant" }
            val calls = if (item.isNull("tool_calls")) null else item.optJSONArray("tool_calls") ?: invalid("tool_calls must be a list.")
            when (role) {
                "system", "developer" -> if (index == 0) add(ChatMessage(role, words(item))) else invalid("Instructions come first.")
                "tool" -> {
                    val name = called[item.opt("tool_call_id")] ?: invalid("A tool result needs the ID of its call.")
                    val result = "Result of $name: " + words(item)
                    if (last == "user") {
                        val before = messages.removeAt(messages.lastIndex)
                        length -= before.content.length; photos -= before.photos.size
                        add(before.copy(content = before.content + "\n" + result))
                    } else add(ChatMessage("user", result))
                }
                "user" -> {
                    val message = ChatMessage(role, words(item, photosAllowed = true), photosOf(item))
                    // Words that come right after tool results belong to the same turn.
                    if (last == "user" && messages.last().content.startsWith("Result of ") && called.isNotEmpty()) {
                        val before = messages.removeAt(messages.lastIndex)
                        length -= before.content.length
                        add(message.copy(content = before.content + "\n\n" + message.content))
                    } else if (last == "user") invalid("Alternate user and assistant messages after optional instructions.")
                    else add(message)
                }
                "assistant" -> {
                    if (last != "user") invalid("Alternate user and assistant messages after optional instructions.")
                    val lines = mutableListOf<String>()
                    if (!item.isNull("content") || calls == null) lines += words(item)
                    for (i in 0 until (calls?.length() ?: 0)) {
                        val call = calls!!.optJSONObject(i) ?: invalid("A tool call is damaged.")
                        val function = call.optJSONObject("function") ?: invalid("A tool call is damaged.")
                        val name = (function.opt("name") as? String)?.takeIf(toolName::matches) ?: invalid("A tool call needs its name.")
                        called[call.opt("id") as? String ?: invalid("A tool call needs an ID.")] = name
                        lines += "I called $name with ${function.optString("arguments", "{}")}"
                    }
                    add(ChatMessage(role, lines.joinToString("\n")))
                }
                else -> invalid("Unknown role.")
            }
        }
        if (messages.last().role != "user") invalid("The last message must be from the user.")
        return messages
    }

    private fun words(item: JSONObject, photosAllowed: Boolean = false): String {
        val raw = item.opt("content") ?: invalid("Each message needs text content.")
        val content = when (raw) {
            is String -> raw
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val part = raw.optJSONObject(i)
                    if (photosAllowed && part?.opt("type") == "image_url") continue
                    if (part == null || part.opt("type") != "text") invalid("Only text and photos are supported.")
                    append(part.opt("text") as? String ?: invalid("Expected a text part."))
                }
            }
            else -> invalid("Each message needs text content.")
        }
        val withPhoto = photosAllowed && raw is JSONArray && (0 until raw.length()).any { raw.optJSONObject(it)?.opt("type") == "image_url" }
        if ((content.isBlank() && !withPhoto) || '\u0000' in content) invalid("A message is empty or invalid.")
        return content
    }

    /** Photos come inside the request. The server never fetches an address a client gives it. */
    private fun photosOf(item: JSONObject): List<ByteString> {
        val parts = item.opt("content") as? JSONArray ?: return emptyList()
        return (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.takeIf { part -> part.opt("type") == "image_url" } }.map { part ->
            val url = part.optJSONObject("image_url")?.opt("url") as? String ?: invalid("A photo needs a data: URL.")
            val head = photoData.matchAt(url, 0) ?: invalid("Send photos as data:image/png, jpeg or webp URLs in base64.")
            if (url.length - head.value.length > MAX_PHOTO_BYTES / 3 * 4 + 4) invalid("A photo is larger than 6 MB.")
            url.substring(head.value.length).decodeBase64()?.takeIf { it.size > 0 } ?: invalid("A photo is damaged.")
        }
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

    fun complete(text: String, finish: CompletionFinish, thinking: String = "", calls: JSONArray? = null): JSONObject =
        response("chat.completion", "message", JSONObject().put("role", "assistant").put("content", if (calls != null && text.isEmpty()) JSONObject.NULL else text).apply {
            if (thinking.isNotEmpty()) put("reasoning_content", thinking)
            if (calls != null) put("tool_calls", calls)
        }, finish)

    private fun response(type: String, field: String, value: JSONObject, finish: CompletionFinish?): JSONObject {
        val choice = JSONObject().put("index", 0).put(field, value)
            .put("finish_reason", finish?.name?.lowercase() ?: JSONObject.NULL)
        return JSONObject().put("id", id).put("object", type).put("created", created)
            .put("model", modelId).put("choices", JSONArray().put(choice))
    }
}
