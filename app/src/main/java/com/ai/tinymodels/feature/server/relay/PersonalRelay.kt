package com.ai.tinymodels.feature.server.relay

import java.io.Closeable
import java.io.IOException
import java.net.Socket
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** An operator-controlled HTTPS origin with a private, fragment-only registration token. */
internal fun isValidRelayUrl(value: String): Boolean {
    val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty() &&
        uri.rawUserInfo == null && uri.rawPath in listOf("", "/") && uri.rawQuery == null &&
        (uri.port == -1 || uri.port in 1..65535) &&
        uri.rawFragment?.matches(Regex("[A-Za-z0-9_-]{32,128}")) == true &&
        value.trim().toHttpUrlOrNull() != null
}

// All protocol fields are flat strings, with request bodies carried as base64.
// Bound parser depth before Android's recursive JSONObject touches remote input.
internal fun isFlatFrame(text: String): Boolean =
    text.length in 2..(96 * 1024) && text.first() == '{' && text.last() == '}' &&
        text.indexOf('{', 1) < 0 && text.indexOf('}') == text.lastIndex &&
        '[' !in text && ']' !in text

/**
 * One opt-in sharing session. Only the HTTPS origin supplied by the user receives
 * the registration token, and only over WSS. No redirects, automatic reconnect,
 * persistence or logging. The phone, not the relay, authenticates client calls.
 */
internal class PersonalRelay : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stopped = CompletableDeferred<Unit>()
    private val ready = CompletableDeferred<String>()
    private val verified = CompletableDeferred<Unit>()
    private val active = AtomicReference<Exchange?>()
    private var transport: WebSocket? = null
    private var probe: Call? = null

    suspend fun connect(relayUrl: String, localPort: Int): String {
        require(localPort in 1..65535 && isValidRelayUrl(relayUrl)) { "Invalid relay configuration" }
        try {
            return withTimeout(18_000) {
                val setup = requireNotNull(relayUrl.trim().toHttpUrlOrNull())
                val origin = setup.newBuilder().fragment(null).build()
                val registration = Request.Builder()
                    .url(origin.newBuilder().addPathSegments("_tinymodels/share").build())
                    .header("Authorization", "Bearer " + setup.fragment)
                    .build()
                synchronized(this@PersonalRelay) {
                    check(transport == null && !stopped.isCompleted)
                    transport = client.newWebSocket(registration, Listener(localPort))
                }
                val session = ready.await()
                val base = origin.newBuilder().addPathSegments("$session/v1").build()
                // Verify the public route reaches the private phone listener. A probe
                // without credentials must fail authentication, not return model data.
                val request = Request.Builder().url(base.newBuilder().addPathSegment("models").build()).build()
                synchronized(this@PersonalRelay) {
                    check(!stopped.isCompleted)
                    probe = client.newCall(request).also { it.enqueue(Probe(session)) }
                }
                verified.await()
                check(!stopped.isCompleted)
                base.toString()
            }
        } catch (failure: Exception) {
            close()
            throw failure
        }
    }

    suspend fun awaitClosed() = stopped.await()

    @Synchronized
    override fun close() {
        if (!stopped.complete(Unit)) return
        val error = IOException("Relay session ended")
        ready.completeExceptionally(error)
        verified.completeExceptionally(error)
        scope.cancel()
        active.getAndSet(null)?.stop()
        probe?.cancel()
        transport?.cancel()
        probe = null
        transport = null
    }

    private inner class Probe(private val session: String) : Callback {
        override fun onFailure(call: Call, e: IOException) = close()

        override fun onResponse(call: Call, response: Response) {
            response.use {
                if (it.code == 401 && it.header("X-TinyModels-Session") == session) verified.complete(Unit)
                else close()
            }
        }
    }

    private data class Exchange(val id: String, val socket: Socket = Socket()) {
        fun stop() { runCatching { socket.close() } }
    }

    private inner class Listener(private val port: Int) : WebSocketListener() {
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = close()
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = close()
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = close()
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) = close()

        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                require(isFlatFrame(text))
                val frame = JSONObject(text)
                when (frame.getString("type")) {
                    "ready" -> {
                        val session = frame.getString("session")
                        check(session.matches(Regex("[A-Za-z0-9_-]{32}")) && ready.complete(session))
                    }
                    "cancel" -> {
                        val exchange = active.get() ?: return
                        if (exchange.id == frame.getString("id") && active.compareAndSet(exchange, null)) exchange.stop()
                    }
                    "request" -> {
                        check(ready.isCompleted && isAllowedRequest(frame))
                        val exchange = Exchange(frame.getString("id"))
                        synchronized(this@PersonalRelay) {
                            check(!stopped.isCompleted && active.compareAndSet(null, exchange))
                            scope.launch { forward(webSocket, exchange, frame) }
                        }
                    }
                    else -> close()
                }
            } catch (_: Exception) {
                close()
            }
        }

        private fun forward(ws: WebSocket, exchange: Exchange, frame: JSONObject) {
            fun send(message: JSONObject): Boolean =
                ws.queueSize() <= 512 * 1024 && ws.send(message.put("id", exchange.id).toString())
            val terminal = try {
                exchange.socket.use { socket ->
                    forwardRequest(frame, port, socket) { outgoing ->
                        check(active.get() === exchange && send(outgoing))
                    }
                }
                "end"
            } catch (_: Exception) {
                "error"
            }
            if (active.compareAndSet(exchange, null) && !send(JSONObject().put("type", terminal))) close()
        }
    }

    private companion object {
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .pingInterval(15, TimeUnit.SECONDS)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
