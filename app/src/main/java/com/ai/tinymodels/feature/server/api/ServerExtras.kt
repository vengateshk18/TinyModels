package com.ai.tinymodels.feature.server.api

import com.ai.tinymodels.domain.voice.VoiceCatalog
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject

/** Something besides chat models that a client can name as its "model". */
internal data class ExtraModel(val id: String, val kind: String)

internal data class PictureCall(
    val modelId: String, val prompt: String, val negative: String, val count: Int, val width: Int?, val height: Int?, val steps: Int?, val seed: Long?
)

internal data class SpeechCall(val text: String, val speaker: Int, val language: String, val speed: Float, val wav: Boolean)

internal data class EmbeddingCall(val modelId: String, val texts: List<String>, val query: Boolean, val base64: Boolean)

/** The app's other engines. Each one throws an [ApiError] that says what is missing when it cannot be used. */
internal interface ServerExtras {
    suspend fun models(): List<ExtraModel>
    /** PNG files. Every one has passed the same safety check as in the app. */
    suspend fun paint(call: PictureCall): List<ByteArray>
    suspend fun speak(call: SpeechCall): ByteArray
    suspend fun embed(call: EmbeddingCall): List<FloatArray>

    companion object {
        const val VOICES = "natural-voices"
        const val SEARCH = "document-search"

        fun missing(what: String): Nothing = throw ApiError(404, "model_not_found", "$what is not downloaded in TinyModels on this phone.")

        val NONE = object : ServerExtras {
            override suspend fun models() = emptyList<ExtraModel>()
            override suspend fun paint(call: PictureCall) = missing("This image model")
            override suspend fun speak(call: SpeechCall) = missing("The voice pack")
            override suspend fun embed(call: EmbeddingCall) = missing("The document search model")
        }
    }
}

internal object ExtrasCodec {
    private const val MAX_TEXT = 4_000
    private const val MAX_TEXTS = 64

    /** The names other servers use for their voices, so existing clients work unchanged. */
    private val otherNames = mapOf(
        "alloy" to "F1", "nova" to "F2", "shimmer" to "F3", "coral" to "F4", "sage" to "F5",
        "echo" to "M1", "fable" to "M2", "onyx" to "M3", "ash" to "M4", "ballad" to "M5", "verse" to "M5"
    )

    fun picture(text: String): PictureCall {
        val body = ChatCodec.body(text)
        body.only("model", "prompt", "negative_prompt", "n", "size", "steps", "seed", "response_format", "user")
        if (!body.isNull("response_format") && body.opt("response_format") != "b64_json") invalid("Only b64_json pictures are supported.")
        val size = if (body.isNull("size") || body.opt("size") == "auto") null
            else Regex("([0-9]{2,4})x([0-9]{2,4})").matchEntire(body.opt("size").toString()) ?: invalid("size must look like 512x512.")
        return PictureCall(
            body.words("model", 200), body.words("prompt", MAX_TEXT), if (body.isNull("negative_prompt")) "" else body.words("negative_prompt", MAX_TEXT),
            body.whole("n", 1, 4) ?: 1, size?.groupValues?.get(1)?.toInt(), size?.groupValues?.get(2)?.toInt(),
            body.whole("steps", 1, 100), body.whole("seed", 0, Int.MAX_VALUE)?.toLong()
        )
    }

    fun speech(text: String): SpeechCall {
        val body = ChatCodec.body(text)
        body.only("model", "input", "voice", "speed", "language", "response_format", "instructions")
        val name = if (body.isNull("voice")) "F1" else body.words("voice", 20)
        val speaker = VoiceCatalog.speaker("natural:" + (otherNames[name.lowercase()] ?: name.uppercase()))
            ?: invalid("Unknown voice. Use F1 to F5 or M1 to M5.")
        val format = if (body.isNull("response_format")) "wav" else body.opt("response_format")
        if (format != "wav" && format != "pcm") invalid("Only wav and pcm audio are supported.")
        val language = if (body.isNull("language")) "en" else body.words("language", 12)
        if (!VoiceCatalog.speaksNaturally(java.util.Locale.forLanguageTag(language))) invalid("The voices do not speak this language.")
        return SpeechCall(body.words("input", MAX_TEXT), speaker, language.substringBefore('-').lowercase(), (ChatCodec.number(body, "speed", .5, 2.0) ?: 1.0).toFloat(), format == "wav")
    }

    fun embedding(text: String): EmbeddingCall {
        val body = ChatCodec.body(text)
        body.only("model", "input", "encoding_format", "input_type", "user")
        val texts = when (val input = body.opt("input")) {
            is String -> listOf(input)
            is JSONArray -> List(input.length()) { input.opt(it) as? String ?: invalid("input must be text or a list of texts.") }
            else -> invalid("input must be text or a list of texts.")
        }
        if (texts.size !in 1..MAX_TEXTS || texts.any { it.isBlank() || it.length > MAX_TEXT || '\u0000' in it }) invalid("Send 1 to $MAX_TEXTS texts of up to $MAX_TEXT characters.")
        val format = if (body.isNull("encoding_format")) "float" else body.opt("encoding_format")
        if (format != "float" && format != "base64") invalid("encoding_format must be float or base64.")
        val type = if (body.isNull("input_type")) "document" else body.opt("input_type")
        if (type != "query" && type != "document") invalid("input_type must be query or document.")
        return EmbeddingCall(body.words("model", 200), texts, type == "query", format == "base64")
    }

    fun pictures(images: List<ByteArray>): JSONObject = JSONObject().put("created", System.currentTimeMillis() / 1000).put("data", JSONArray().apply {
        images.forEach { put(JSONObject().put("b64_json", java.util.Base64.getEncoder().encodeToString(it))) }
    })

    fun embeddings(call: EmbeddingCall, vectors: List<FloatArray>): JSONObject = JSONObject().put("object", "list").put("model", call.modelId).put("data", JSONArray().apply {
        vectors.forEachIndexed { index, vector ->
            val value: Any = if (call.base64) java.util.Base64.getEncoder().encodeToString(
                ByteBuffer.allocate(vector.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { vector.forEach { putFloat(it) } }.array()
            ) else JSONArray().apply { vector.forEach { put(it.toDouble()) } }
            put(JSONObject().put("object", "embedding").put("index", index).put("embedding", value))
        }
    })

    private fun JSONObject.only(vararg names: String) {
        keys().asSequence().firstOrNull { it !in names }?.let { invalid("Unsupported parameter: ${it.filter(Char::isLetterOrDigit).take(40)}") }
    }

    private fun JSONObject.words(name: String, max: Int): String {
        val value = opt(name) as? String
        if (value.isNullOrBlank() || value.length > max || '\u0000' in value) invalid("$name must be text of up to $max characters.")
        return value
    }

    private fun JSONObject.whole(name: String, min: Int, max: Int): Int? = ChatCodec.number(this, name, min.toDouble(), max.toDouble())?.let {
        if (it % 1.0 != 0.0) invalid("$name must be a whole number.")
        it.toInt()
    }
}
