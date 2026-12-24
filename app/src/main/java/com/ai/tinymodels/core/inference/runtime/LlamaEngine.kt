package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.inference.tools.ToolCallRequest
import com.ai.tinymodels.domain.model.SamplerSettings
import com.ai.tinymodels.llama.LlamaApi
import com.ai.tinymodels.llama.LlamaListener
import com.ai.tinymodels.llama.LlamaPromptTooLongException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Everything the model is shown for one reply, in the OpenAI message shape llama.cpp's templates read. */
internal data class LlamaPrompt(
    val messagesJson: String,
    val toolsJson: String?,
    val thinking: Boolean,
    /** One file for each {"type":"photo"} in the messages, in the same order. */
    val photos: List<String> = emptyList()
) {
    val photoBytes: Array<ByteArray> get() = photos.map { it.toByteArray() }.toTypedArray()
}

internal data class LlamaReply(
    val chunk: ChatStreamChunk,
    val toolCalls: List<ToolCallRequest>,
    val promptTokens: Int,
    /** Prompt tokens that were still in memory from the last turn and did not have to be read again. */
    val reusedTokens: Int,
    val generatedTokens: Int
) {
    companion object {
        fun chunk(answer: String, thinking: String) = ChatStreamChunk(
            answer, thinking,
            buildList {
                if (thinking.isNotEmpty()) add(ChatSegment(ChatSegment.Type.THINKING, thinking))
                if (answer.isNotEmpty()) add(ChatSegment(ChatSegment.Type.ANSWER, answer))
            }
        )
    }
}

/** One loaded model. */
internal interface LlamaEngine {
    val contextTokens: Int

    /** True when the model's own chat template knows how to list and call tools. */
    val supportsTools: Boolean
    val supportsPhotos: Boolean
    suspend fun countTokens(prompt: LlamaPrompt): Int

    /** [onText] gets the whole reply so far, on the engine's thread, and returns false to stop. */
    suspend fun generate(
        prompt: LlamaPrompt, maxTokens: Int, sampler: SamplerSettings, onText: (ChatStreamChunk) -> Boolean
    ): LlamaReply

    /** Stops any reply and returns once the memory is free. */
    suspend fun close()
}

/**
 * The engine in libtinyllama.so.
 *
 * One thread makes every native call. A caller that is cancelled leaves at once, while the native
 * reply it started winds down on that thread; the next reply and the release queue up behind it.
 * So two calls can never overlap, and weights are never freed while a reply still reads them.
 */
internal class NativeLlamaEngine private constructor(
    private val api: LlamaApi,
    private val thread: ExecutorService,
    private var handle: Long,
    override val contextTokens: Int,
    override val supportsTools: Boolean,
    override val supportsPhotos: Boolean
) : LlamaEngine {
    private val requestIds = AtomicLong()
    private val lock = Any()
    private var closing = false
    private val freed = CompletableDeferred<Unit>()

    override suspend fun countTokens(prompt: LlamaPrompt): Int = thread.call {
        api.countTokens(openHandle(), prompt.messagesJson.toByteArray(), prompt.photoBytes, prompt.toolsJson?.toByteArray(), prompt.thinking)
    }

    override suspend fun generate(
        prompt: LlamaPrompt, maxTokens: Int, sampler: SamplerSettings, onText: (ChatStreamChunk) -> Boolean
    ): LlamaReply {
        val id = requestIds.incrementAndGet()
        return thread.call(onCancel = { stop(id) }) {
            var reply: LlamaReply? = null
            try {
                api.generate(
                    openHandle(), id, prompt.messagesJson.toByteArray(), prompt.photoBytes, prompt.toolsJson?.toByteArray(), prompt.thinking,
                    maxTokens, sampler.temperature.toFloat(), sampler.topK, sampler.topP.toFloat(),
                    object : LlamaListener {
                        private var percent = -1
                        override fun onPhoto(progress: Float) {
                            val now = (progress * 100).toInt()
                            if (now != percent) onText(ChatStreamChunk(photoPercent = now))
                            percent = now
                        }

                        override fun onText(content: ByteArray, reasoning: ByteArray) =
                            onText(LlamaReply.chunk(String(content), String(reasoning)))

                        override fun onDone(
                            stop: Int, content: ByteArray, reasoning: ByteArray, toolCalls: ByteArray,
                            promptTokens: Int, reusedTokens: Int, generatedTokens: Int, promptMs: Long, generateMs: Long
                        ) {
                            ggufLog(
                                "reply: stop=$stop prompt=$promptTokens reused=$reusedTokens in ${promptMs}ms, " +
                                    "wrote=$generatedTokens in ${generateMs}ms"
                            )
                            reply = LlamaReply(
                                LlamaReply.chunk(String(content), String(reasoning)), parseToolCalls(String(toolCalls)),
                                promptTokens, reusedTokens, generatedTokens
                            )
                        }
                    }
                )
            } catch (_: LlamaPromptTooLongException) {
                throw ContextBudgetExceededException()
            }
            checkNotNull(reply) { "The model ended without a reply" }
        }
    }

    override suspend fun close() = withContext(NonCancellable) {
        synchronized(lock) {
            if (!closing) {
                closing = true
                api.stop(handle, Long.MAX_VALUE)
                thread.execute {
                    val old = synchronized(lock) { handle.also { handle = 0 } }
                    try { api.free(old) } finally { freed.complete(Unit) }
                }
                thread.shutdown()
            }
        }
        freed.await()
    }

    private fun stop(id: Long) = synchronized(lock) { if (handle != 0L) api.stop(handle, id) }

    private fun openHandle(): Long = synchronized(lock) {
        check(!closing) { RELEASED }
        handle
    }

    companion object {
        private const val RELEASED = "The model was released"

        suspend fun open(api: LlamaApi, path: String, projector: String?, contextTokens: Int, threads: Int): NativeLlamaEngine {
            val thread = Executors.newSingleThreadExecutor { Thread(it, "llama-engine").apply { isDaemon = true } }
            val engine = try {
                // A load cannot be interrupted; wait for it so the handle is never lost.
                withContext(NonCancellable) {
                    thread.call {
                        val cpu = api.cpuLibrary
                        check(cpu.isNotEmpty()) { "This phone's processor is not supported" }
                        val handle = api.load(path.toByteArray(), projector?.toByteArray(), contextTokens, threads)
                        ggufLog("load: own engine ready, cpu=$cpu threads=$threads photos=${projector != null}")
                        NativeLlamaEngine(api, thread, handle, api.contextSize(handle), api.supportsTools(handle), api.supportsPhotos(handle))
                    }
                }
            } catch (failure: Throwable) {
                thread.shutdown()
                throw failure
            }
            try {
                currentCoroutineContext().ensureActive()
            } catch (left: Throwable) {
                engine.close()
                throw left
            }
            return engine
        }

        private suspend fun <T> ExecutorService.call(onCancel: () -> Unit = {}, block: () -> T): T =
            suspendCancellableCoroutine { caller ->
                caller.invokeOnCancellation { onCancel() }
                try {
                    execute { if (caller.isActive) caller.resumeWith(runCatching(block)) }
                } catch (_: RejectedExecutionException) {
                    caller.resumeWithException(IllegalStateException(RELEASED))
                }
            }

        private fun parseToolCalls(json: String): List<ToolCallRequest> {
            if (json.isEmpty()) return emptyList()
            val calls = JSONArray(json)
            return List(calls.length()) { index ->
                val call = calls.getJSONObject(index)
                val arguments = runCatching { JSONObject(call.getString("arguments")) }.getOrDefault(JSONObject())
                ToolCallRequest(call.getString("name"), arguments.keys().asSequence().associateWith { arguments.get(it).toString() })
            }
        }
    }
}
