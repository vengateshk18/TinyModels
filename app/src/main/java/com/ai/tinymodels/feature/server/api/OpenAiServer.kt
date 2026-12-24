package com.ai.tinymodels.feature.server.api

import com.ai.tinymodels.feature.server.ServerTurnQueue
import com.ai.tinymodels.feature.server.ServerTurnSource
import com.ai.tinymodels.feature.server.ServerQueueFull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * One listener per sharing session. The caller supplies the active Wi-Fi or loopback address,
 * never a wildcard. The suspend generator must emit visible text deltas and honor cancellation.
 * All API requests are stateless; nothing here accesses chat history, tools or model files.
 */
internal class OpenAiServer(
    private val address: InetAddress,
    private val port: Int,
    apiKey: String,
    private val modelId: String,
    private val isAccepting: () -> Boolean = { true },
    private val modelIds: suspend () -> List<String> = { listOf(modelId) },
    private val turns: ServerTurnQueue = ServerTurnQueue(),
    private val generate: suspend (ChatRequest, suspend (String) -> Unit) -> CompletionFinish,
) : Closeable {
    init {
        require(!address.isAnyLocalAddress && !address.isMulticastAddress)
        require(port in 0..65535)
        require(modelId.matches(Regex("[A-Za-z0-9._-]{1,200}")) && modelId != "." && modelId != "..")
    }

    private val credential = AtomicReference(checkedKey(apiKey))
    private val requests = AtomicLong()
    private val errors = AtomicLong()

    /** Session totals only; no client IPs, request bodies or prompts retained. */
    val requestCount: Long get() = requests.get()
    val errorCount: Long get() = errors.get()

    /** Existing generations finish. All future authorizations require the replacement key. */
    @Synchronized
    fun rotateKey(newKey: String) {
        check(scope.isActive && listener != null)
        credential.set(checkedKey(newKey))
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clients = mutableSetOf<Socket>()
    private val created = System.currentTimeMillis() / 1000
    private var listener: ServerSocket? = null

    /** Bind synchronously on an IO thread; port 0 lets the OS choose the port. */
    @Synchronized
    fun start(): Int {
        check(scope.isActive && listener == null)
        val server = ServerSocket()
        try {
            server.bind(InetSocketAddress(address, port), MAX_CLIENTS)
        } catch (failure: Exception) {
            server.close()
            throw failure
        }
        listener = server
        scope.launch { acceptClients(server) }
        return server.localPort
    }

    @Synchronized
    override fun close() {
        turns.close()
        scope.cancel()
        credential.set("")
        runCatching { listener?.close() }
        listener = null
        clients.toList().forEach { runCatching { it.close() } }
        clients.clear()
    }

    private fun acceptClients(server: ServerSocket) {
        try {
            while (scope.isActive) {
                val socket = server.accept()
                val accepted = synchronized(this) {
                    scope.isActive && clients.size < MAX_CLIENTS && clients.add(socket)
                }
                if (!accepted) {
                    socket.close()
                    continue
                }
                scope.launch {
                    try {
                        socket.tcpNoDelay = true
                        serve(ApiConnection(socket))
                    } catch (_: IOException) {
                        // Peer disconnect, invalid transport or stopped listener.
                    }
                }.invokeOnCompletion {
                    runCatching { socket.close() }
                    synchronized(this) { clients.remove(socket) }
                }
            }
        } catch (_: IOException) {
            // close() interrupts accept(). Fail closed on any other listener error.
            close()
        }
    }

    private suspend fun serve(client: ApiConnection) {
        fun fail(error: ApiError) {
            errors.incrementAndGet()
            client.error(error)
        }
        try {
            requests.incrementAndGet()
            val request = client.readRequest {
                if (!isAccepting()) throw ApiError(503, "server_unavailable", "This sharing session has ended.")
                credential.get()
            }
            when {
                request.path == "/v1/models" || request.path.startsWith("/v1/models/") -> {
                    requireMethod(request.method, "GET")
                    val ids = modelIds().toSet()
                    fun card(id: String) = JSONObject().put("id", id).put("object", "model")
                        .put("created", created).put("owned_by", "tinymodels")
                    if (request.path == "/v1/models") {
                        val rows = JSONArray()
                        ids.forEach { rows.put(card(it)) }
                        client.json(JSONObject().put("object", "list").put("data", rows))
                    } else {
                        val id = request.path.removePrefix("/v1/models/")
                        if (id !in ids) unknownModel()
                        client.json(card(id))
                    }
                }
                request.path == "/v1/chat/completions" -> {
                    requireMethod(request.method, "POST")
                    val call = ChatCodec.parse(request.body, modelIds().toSet())
                    complete(call, client)
                }
                else -> throw ApiError(404, "not_found", "Unknown endpoint.")
            }
        } catch (failure: ApiError) {
            fail(failure)
        } catch (_: ServerQueueFull) {
            fail(ApiError(429, "queue_full", "The inference queue is full. Retry later."))
        } catch (_: ChatInputException) {
            fail(ApiError(400, "invalid_prompt", "The prompt or settings are unsupported for this model."))
        } catch (_: TimeoutCancellationException) {
            fail(ApiError(504, "timeout", "Generation timed out."))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // No exception text here: it could include private prompts, paths or model internals.
            fail(ApiError(500, "server_error", "The request could not be completed."))
        }
    }

    private fun requireMethod(actual: String, expected: String) {
        if (actual != expected) throw ApiError(405, "method_not_allowed", "Use $expected for this endpoint.")
    }

    private suspend fun complete(call: ChatCall, client: ApiConnection) = coroutineScope {
        val requestScope = this
        val disconnect = launch(Dispatchers.IO) {
            client.awaitDisconnect()
            if (isActive) requestScope.cancel()
        }
        try {
            val answer = ChatResponse(call.request.modelId)
            val text = StringBuilder()
            var length = 0
            fun beginStream() = client.sendEvent(answer.chunk(JSONObject().put("role", "assistant")))
            withTimeout(180_000) {
                turns.run(ServerTurnSource.API) {
                    if (!isAccepting()) throw ApiError(503, "server_unavailable", "This sharing session has ended.")
                    val finish = generate(call.request) { delta ->
                        currentCoroutineContext().ensureActive()
                        if (delta.isNotEmpty()) {
                            if (delta.length > 131_072 - length) {
                                throw ApiError(500, "output_limit", "The response exceeded the output limit.")
                            }
                            if (call.stream) {
                                if (length == 0) beginStream()
                                client.sendEvent(answer.chunk(JSONObject().put("content", delta)))
                            } else {
                                text.append(delta)
                            }
                            length += delta.length
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    if (call.stream) {
                        if (length == 0) beginStream()
                        client.sendEvent(answer.chunk(JSONObject(), finish))
                        client.done()
                    } else {
                        client.json(answer.complete(text.toString(), finish))
                    }
                }
            }
        } finally {
            disconnect.cancel()
            client.stopWatching()
        }
    }

    private companion object {
        const val MAX_CLIENTS = 8

        fun checkedKey(key: String): String = key.also {
            require(it.length in 16..256 && it.all { char -> char.code in 33..126 })
        }
    }
}
