package com.ai.tinymodels.llama

/** The prompt alone is larger than the context window. */
class LlamaPromptTooLongException(message: String) : IllegalStateException(message)

/** Called on the thread that runs [LlamaNative.generate]. All text is UTF-8. */
interface LlamaListener {
    /** The whole reply so far. Return false to stop. */
    fun onText(content: ByteArray, reasoning: ByteArray): Boolean

    /** From 0 to 1 while a photo is read. Photos the engine remembers are not read again. */
    fun onPhoto(progress: Float)

    /** [stop] is 0 finished, 1 token limit, 2 window full, 3 cancelled. */
    fun onDone(
        stop: Int, content: ByteArray, reasoning: ByteArray, toolCalls: ByteArray,
        promptTokens: Int, reusedTokens: Int, generatedTokens: Int, promptMs: Long, generateMs: Long
    )
}

/**
 * The native engine's calls. A handle must be used by one thread at a time, except for [stop].
 * Messages are OpenAI-style JSON, where {"type":"photo"} in a content array stands for the next of the
 * photo files. Failures arrive as [IllegalStateException]. An interface so the app's logic can be tested
 * without the native library.
 */
interface LlamaApi {
    /** Loads the library and the fastest CPU code this phone can run, and names it. Throws [LinkageError] when the library is missing. */
    val cpuLibrary: String
    /** Writes a copy of a photo reader that phones run about three times as fast. False when there is nothing to gain. */
    fun writeCompactProjector(from: ByteArray, to: ByteArray): Boolean
    fun load(path: ByteArray, projector: ByteArray?, contextTokens: Int, threads: Int): Long
    fun free(handle: Long)
    fun stop(handle: Long, requestId: Long)
    fun contextSize(handle: Long): Int
    fun supportsTools(handle: Long): Boolean
    fun supportsPhotos(handle: Long): Boolean
    fun countTokens(handle: Long, messages: ByteArray, photos: Array<ByteArray>, tools: ByteArray?, thinking: Boolean): Int
    fun generate(
        handle: Long, requestId: Long, messages: ByteArray, photos: Array<ByteArray>, tools: ByteArray?, thinking: Boolean,
        maxTokens: Int, temperature: Float, topK: Int, topP: Float, listener: LlamaListener
    )
}

/** Turns texts into vectors of length one. Same rules as [LlamaApi]: one thread, except for [stopEmbedder]. */
interface EmbedderApi {
    val cpuLibrary: String
    fun loadEmbedder(path: ByteArray, threads: Int): Long
    fun freeEmbedder(handle: Long)
    fun stopEmbedder(handle: Long)
    /** One vector for each UTF-8 text; fewer after [stopEmbedder]. */
    fun embed(handle: Long, texts: Array<ByteArray>): Array<FloatArray>
}

/** Says how likely single next tokens are. Same rules as [LlamaApi]: one thread for each handle. */
interface ScorerApi {
    val cpuLibrary: String
    fun loadScorer(path: ByteArray, threads: Int): Long
    fun freeScorer(handle: Long)
    /** [tokens] holds all rows one after the other, [lengths] their sizes. The answer has one value for each wanted token of each row. */
    fun score(handle: Long, tokens: IntArray, lengths: IntArray, wanted: IntArray): FloatArray
}

/** libtinyllama.so (jni.cpp). */
object LlamaNative : LlamaApi, EmbedderApi, ScorerApi {
    override val cpuLibrary: String by lazy {
        System.loadLibrary("tinyllama")
        prepare()
    }

    private external fun prepare(): String
    external override fun writeCompactProjector(from: ByteArray, to: ByteArray): Boolean
    external override fun load(path: ByteArray, projector: ByteArray?, contextTokens: Int, threads: Int): Long
    external override fun free(handle: Long)
    external override fun stop(handle: Long, requestId: Long)
    external override fun contextSize(handle: Long): Int
    external override fun supportsTools(handle: Long): Boolean
    external override fun supportsPhotos(handle: Long): Boolean
    external override fun countTokens(handle: Long, messages: ByteArray, photos: Array<ByteArray>, tools: ByteArray?, thinking: Boolean): Int
    external override fun generate(
        handle: Long, requestId: Long, messages: ByteArray, photos: Array<ByteArray>, tools: ByteArray?, thinking: Boolean,
        maxTokens: Int, temperature: Float, topK: Int, topP: Float, listener: LlamaListener
    )
    external override fun loadEmbedder(path: ByteArray, threads: Int): Long
    external override fun freeEmbedder(handle: Long)
    external override fun stopEmbedder(handle: Long)
    external override fun embed(handle: Long, texts: Array<ByteArray>): Array<FloatArray>
    external override fun loadScorer(path: ByteArray, threads: Int): Long
    external override fun freeScorer(handle: Long)
    external override fun score(handle: Long, tokens: IntArray, lengths: IntArray, wanted: IntArray): FloatArray
}
