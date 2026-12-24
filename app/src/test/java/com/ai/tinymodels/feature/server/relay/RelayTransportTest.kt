package com.ai.tinymodels.feature.server.relay

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RelayTransportTest {
    private fun frame() = JSONObject().put("type", "request").put("id", "a".repeat(24))
        .put("path", "/v1/models").put("method", "GET").put("body", "").put("authorization", "Bearer client-key")

    @Test fun restrictRemoteRequestsToOpenAiEndpointsOnly() {
        assertTrue(isAllowedRequest(frame()))
        assertTrue(isAllowedRequest(frame().put("path", "/v1/models/model-test.gguf")))
        assertTrue(isAllowedRequest(frame().put("method", "POST").put("path", "/v1/chat/completions")))
        listOf("/v1/models/..", "/v1/models/../foo", "/v1/models?q=test", "/v1/models/%0d%0a", "/admin",
            "http://elsewhere.example/", "/v1/models\r\nX-Extra: header").forEach {
            assertFalse(it, isAllowedRequest(frame().put("path", it)))
        }
        assertFalse(isAllowedRequest(frame().put("method", "DELETE")))
        assertFalse(isAllowedRequest(frame().put("authorization", "Bearer test\r\nHost: elsewhere")))
        assertFalse(isAllowedRequest(frame().put("id", "123")))
        assertFalse(isAllowedRequest(frame().put("body", "bad")))
    }

    @Test fun forwardVisibleChunksBeforePhoneResponseEnds() {
        val first = CountDownLatch(1)
        val request = mutableListOf<String>()
        val received = mutableListOf<String>()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { local ->
            val worker = thread(isDaemon = true) {
                local.accept().use { client ->
                    val reader = client.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        request.add(line)
                    }
                    val out = client.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream; charset=utf-8\r\n\r\ndata: one\n\n".toByteArray())
                    out.flush()
                    if (first.await(3, TimeUnit.SECONDS)) out.write("data: [DONE]\n\n".toByteArray())
                }
            }
            Socket().use { socket ->
                forwardRequest(frame(), local.localPort, socket) { message ->
                    if (message.getString("type") == "response") {
                        assertTrue(message.getBoolean("sse"))
                        assertEquals(200, message.getInt("status"))
                    } else {
                        received.add(String(Base64.getDecoder().decode(message.getString("body"))))
                        first.countDown()
                    }
                }
            }
            worker.join(3000)
        }
        assertTrue("Authorization: Bearer client-key" in request)
        assertEquals("GET /v1/models HTTP/1.1", request.first())
        assertEquals("data: one\n\ndata: [DONE]\n\n", received.joinToString(""))
    }
}
