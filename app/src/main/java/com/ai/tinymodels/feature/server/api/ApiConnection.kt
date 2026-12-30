package com.ai.tinymodels.feature.server.api

import okio.buffer
import okio.sink
import okio.source
import org.json.JSONObject
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * One HTTP/1.1 request per socket. No filesystem, redirects, proxying, keep-alive or pipelining.
 * Only fixed-length UTF-8 JSON uploads are accepted. SSE is delimited by connection close.
 */
internal class ApiConnection(private val socket: Socket) {
    private val input = socket.source().buffer()
    private val output = socket.sink().buffer()
    private var started = false
    private var streaming = false

    /** [largest] is asked once the key is known to be right, so strangers cannot make the phone hold big uploads. */
    fun readRequest(largest: (path: String) -> Int = { SMALL_BODY }, apiKey: () -> String): ApiRequest {
        input.timeout().deadline(10, TimeUnit.SECONDS)
        output.timeout().timeout(10, TimeUnit.SECONDS)
        val parts = line().split(' ')
        if (parts.size != 3 || !parts[1].startsWith('/') || parts[2] != "HTTP/1.1") {
            invalid("Expected an HTTP/1.1 request.")
        }
        val (method, path) = parts
        val headers = readHeaders()
        if (headers["host"].isNullOrBlank()) invalid("A Host header is required.")
        if ("transfer-encoding" in headers || "content-encoding" in headers || "upgrade" in headers) {
            invalid("Encoded requests and protocol upgrades are not supported.")
        }
        if ("expect" in headers) throw ApiError(417, "unsupported_expectation", "Expect is unsupported.")
        val auth = headers["authorization"].orEmpty()
        val presented = auth.substringAfter(' ', "").toByteArray()
        fun verifyKey() {
            if (presented.isEmpty() || !auth.startsWith("Bearer ", ignoreCase = true) ||
                !MessageDigest.isEqual(presented, apiKey().toByteArray())
            ) {
                throw ApiError(401, "invalid_api_key", "Provide a valid bearer token.")
            }
        }
        verifyKey()
        val size = headers["content-length"]?.let {
            if (it.isEmpty() || it.any { c -> c !in '0'..'9' }) invalid("Invalid Content-Length.")
            val length = it.toIntOrNull()
            if (length == null || length > SMALL_BODY && length > largest(path)) throw ApiError(413, "request_too_large", "The request is too large.")
            length
        }
        if (method == "GET" && size != null && size != 0) invalid("GET cannot include a body.")
        // A photo over Wi-Fi may take a while.
        if (size != null && size > SMALL_BODY) input.timeout().deadline(60, TimeUnit.SECONDS)
        val body = if (method == "POST") {
            if (size == null) throw ApiError(411, "length_required", "Content-Length is required.")
            if (!headers["content-type"].orEmpty().substringBefore(';').trim().equals("application/json", true)) {
                throw ApiError(415, "invalid_content_type", "Send application/json.")
            }
            try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input.readByteArray(size.toLong()))).toString()
            } catch (_: CharacterCodingException) {
                invalid("Send UTF-8 JSON.")
            }
        } else ""
        // Rotation also revokes a request that was still uploading its body.
        verifyKey()
        input.timeout().clearDeadline()
        return ApiRequest(method, path, body)
    }

    private fun line(): String {
        val end = input.indexOf(10, 0, 4_098)
        if (end < 1) invalid("Invalid or oversized HTTP line.")
        val line = input.readUtf8(end - 1)
        if (input.readByte().toInt() != 13 || input.readByte().toInt() != 10 ||
            line.any { it.code !in 32..126 && it != '\t' }
        ) invalid("Invalid HTTP line.")
        return line
    }

    private fun readHeaders(): Map<String, String> {
        val headers = mutableMapOf<String, String>()
        var bytes = 0
        while (true) {
            val line = line()
            if (line.isEmpty()) return headers
            bytes += line.length + 2
            if (bytes > 16_384 || headers.size >= 64) invalid("Too many HTTP headers.")
            val colon = line.indexOf(':')
            if (colon < 1) invalid("Malformed HTTP header.")
            val name = line.substring(0, colon).lowercase()
            if (name.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' }) {
                invalid("Malformed HTTP header name.")
            }
            if (headers.put(name, line.substring(colon + 1).trim()) != null) invalid("Duplicate HTTP header.")
        }
    }

    // Any byte after the request body is pipelining, and EOF means the caller disconnected.
    fun awaitDisconnect() {
        try {
            input.exhausted()
        } catch (_: IOException) {
            // A reset connection is also a disconnect.
        }
    }

    fun stopWatching() {
        runCatching { socket.shutdownInput() }
    }

    fun json(payload: JSONObject, status: Int = 200) {
        val bytes = payload.toString().toByteArray()
        headers(status, "application/json", bytes.size)
        output.write(bytes).flush()
    }

    fun bytes(content: ByteArray, type: String) {
        headers(200, type, content.size)
        output.write(content).flush()
    }

    fun sendEvent(payload: JSONObject) {
        if (!started) {
            headers(200, "text/event-stream", null)
            streaming = true
        }
        output.writeUtf8("data: $payload\n\n").flush()
    }

    fun done() {
        output.writeUtf8("data: [DONE]\n\n").flush()
        streaming = false
    }

    fun error(error: ApiError) {
        when {
            !started -> json(error.json(), error.status)
            streaming -> {
                sendEvent(error.json())
                done()
            }
        }
    }

    private fun headers(status: Int, type: String, length: Int?) {
        check(!started)
        started = true
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            411 -> "Length Required"
            413 -> "Content Too Large"
            415 -> "Unsupported Media Type"
            417 -> "Expectation Failed"
            429 -> "Too Many Requests"
            503 -> "Service Unavailable"
            504 -> "Gateway Timeout"
            else -> "Internal Server Error"
        }
        output.writeUtf8("HTTP/1.1 $status $reason\r\n")
            .writeUtf8("Content-Type: $type${if (type.startsWith("audio/")) "" else "; charset=utf-8"}\r\n")
            .writeUtf8("Connection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n")
        if (status == 401) output.writeUtf8("WWW-Authenticate: Bearer\r\n")
        if (length == null) output.writeUtf8("X-Accel-Buffering: no\r\n")
        else output.writeUtf8("Content-Length: $length\r\n")
        output.writeUtf8("\r\n")
    }
}

internal const val SMALL_BODY = 65_536

internal data class ApiRequest(val method: String, val path: String, val body: String)
