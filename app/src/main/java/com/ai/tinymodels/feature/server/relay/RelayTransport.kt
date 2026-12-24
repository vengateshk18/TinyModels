package com.ai.tinymodels.feature.server.relay

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Base64
import okio.buffer
import okio.source
import org.json.JSONObject

// A relay may supply data, not a destination, headers or a proxy path.
private val modelPath = Regex("/v1/models(?:/[a-zA-Z0-9_~-][a-zA-Z0-9_.~-]{0,255})?")
private val bearer = Regex("Bearer [a-zA-Z0-9_.~-]{1,256}")
private val requestId = Regex("[0-9a-f]{24}")

internal fun isAllowedRequest(frame: JSONObject): Boolean {
    if (frame.optString("type") != "request" || !requestId.matches(frame.optString("id"))) return false
    val authorization = frame.optString("authorization")
    if (authorization.isNotEmpty() && !bearer.matches(authorization)) return false
    val path = frame.optString("path")
    return when (frame.optString("method")) {
        "GET" -> modelPath.matches(path) && frame.optString("body").isEmpty()
        "POST" -> path == "/v1/chat/completions" && frame.optString("body").length <= 87384
        else -> false
    }
}

/** Only ever connects to our own in-process IPv4 loopback server. */
internal fun forwardRequest(
    frame: JSONObject,
    port: Int,
    socket: Socket,
    emit: (JSONObject) -> Unit,
) {
    require(isAllowedRequest(frame))
    val body = Base64.getDecoder().decode(frame.optString("body"))
    require(body.size <= 65536)
    val auth = frame.optString("authorization")
    val headers = buildString {
        append(frame.getString("method")).append(' ').append(frame.getString("path")).append(" HTTP/1.1\r\n")
        append("Host: 127.0.0.1:").append(port).append("\r\nConnection: close\r\n")
        if (auth.isNotEmpty()) append("Authorization: ").append(auth).append("\r\n")
        if (frame.getString("method") == "POST") {
            append("Content-Type: application/json\r\nContent-Length: ").append(body.size).append("\r\n")
        }
        append("\r\n")
    }
    socket.connect(InetSocketAddress("127.0.0.1", port), 3_000)
    socket.soTimeout = 300_000
    socket.getOutputStream().apply {
        write(headers.toByteArray(Charsets.US_ASCII))
        write(body)
        flush()
    }

    // The embedded HTTP server sets Connection: close; it never sends chunked encoding.
    val input = socket.source().buffer()
    val status = input.readUtf8LineStrict(1024).split(" ").getOrNull(1)?.toIntOrNull()
    if (status == null || status !in 200..599) throw IOException("Invalid local response")
    var sse = false
    var length: Long? = null
    var count = 0
    while (true) {
        if (++count > 48) throw IOException("Invalid local response")
        val header = input.readUtf8LineStrict(4096)
        if (header.isEmpty()) break
        val value = header.substringAfter(':').trim()
        when (header.substringBefore(':').lowercase()) {
            "content-type" -> sse = value.substringBefore(';').equals("text/event-stream", ignoreCase = true)
            "content-length" -> length = value.toLong()
            "transfer-encoding" -> throw IOException("Unexpected response encoding")
        }
    }
    emit(JSONObject().put("type", "response").put("status", status).put("sse", sse))
    val data = ByteArray(8192)
    var received = 0L
    while (true) {
        val size = input.read(data)
        if (size < 0) break
        received += size
        if (received > 16L * 1024 * 1024) throw IOException("Response limit exceeded")
        emit(JSONObject().put("type", "data").put("body", Base64.getEncoder().encodeToString(data.copyOf(size))))
    }
    if (length != null && length != received) throw IOException("Incomplete local response")
}
