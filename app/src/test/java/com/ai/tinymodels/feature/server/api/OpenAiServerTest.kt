package com.ai.tinymodels.feature.server.api

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class OpenAiServerTest {
    private val loopback = InetAddress.getByName("127.0.0.1")
    private val key = "tm-test-abcdefghijklmnopqrstuvwxyz"
    private val auth = "Authorization: Bearer $key"
    private val model = "tiny-gguf"
    private val body = """{"model":"tiny-gguf","messages":[{"role":"user","content":"Hello"}]}"""
    private val chat = "POST /v1/chat/completions"
    private val models = "GET /v1/models"

    private fun server(
        handler: suspend (ChatRequest, suspend (String) -> Unit) -> CompletionFinish =
            { _, emit -> emit("Hello"); CompletionFinish.STOP },
    ) = OpenAiServer(loopback, 0, key, model, generate = handler)

    private fun send(port: Int, request: String, headers: String = auth, json: String? = null): Socket {
        val socket = Socket(loopback, port).apply { soTimeout = 4_000 }
        val bytes = json?.toByteArray()
        val preamble = buildString {
            append("$request HTTP/1.1\r\nHost: localhost:$port\r\n")
            if (headers.isNotEmpty()) append("$headers\r\n")
            if (bytes != null) append("Content-Type: application/json\r\nContent-Length: ${bytes.size}\r\n")
            append("\r\n")
        }
        socket.getOutputStream().apply {
            write(preamble.toByteArray())
            bytes?.let { write(it) }
            flush()
        }
        return socket
    }

    private fun call(port: Int, request: String, headers: String = auth, json: String? = null) =
        send(port, request, headers, json).use { it.getInputStream().bufferedReader().readText() }

    /**
     * Linux can finish one last handshake while the listening thread wakes up from close(). Such a late
     * caller must get no answer, and soon after the port must refuse everyone.
     */
    private fun stopsAnswering(port: Int): Boolean {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (System.nanoTime() < deadline) {
            val late = runCatching { send(port, models) }.getOrNull() ?: return true
            val answer = late.use { runCatching { it.getInputStream().read() }.getOrDefault(-1) }
            assertEquals("a stopped server answered", -1, answer)
            Thread.sleep(20)
        }
        return false
    }

    private fun String.payload() = JSONObject(substringAfter("\r\n\r\n"))
    private fun String.status(code: Int) = assertTrue(take(100), startsWith("HTTP/1.1 $code "))

    @Test fun modelsRequireTheSessionKeyAndListOnlyTheSelectedModel() {
        server().use { s ->
            val p = s.start()
            for (h in listOf("", "Authorization: Bearer nope", "Authorization: Basic $key")) {
                val reply = call(p, models, h)
                reply.status(401)
                assertFalse(reply.contains(key))
                assertFalse(reply.contains(model))
                assertTrue(reply.payload().has("error"))
            }
            val list = call(p, models)
            list.status(200)
            assertEquals("list", list.payload().getString("object"))
            assertFalse(list.contains("Access-Control-Allow-Origin", ignoreCase = true))
            assertTrue(list.contains("Cache-Control: no-store"))
            val data = list.payload().getJSONArray("data")
            assertEquals(1, data.length())
            assertEquals(model, data.getJSONObject(0).getString("id"))
            val item = call(p, "$models/$model")
            item.status(200)
            assertEquals(model, item.payload().getString("id"))
            call(p, "$models/other").status(404)
        }
    }

    @Test fun jsonIsStatelessAndReturnsTheEntireAssistantAnswer() {
        var received: ChatRequest? = null
        server { prompt, emit ->
            received = prompt
            emit("こんにちは")
            emit("\nworld")
            CompletionFinish.LENGTH
        }.use { s ->
            val p = s.start()
            val json = """{"model":"tiny-gguf","messages":[{"role":"system","content":"Be concise."},{"role":"user","content":[{"type":"text","text":"Écho"}]}],"max_completion_tokens":18,"temperature":0.4,"top_p":0.8}"""
            val reply = call(p, chat, json = json)
            reply.status(200)
            val response = reply.payload()
            assertEquals("chat.completion", response.getString("object"))
            assertEquals(model, response.getString("model"))
            val choice = response.getJSONArray("choices").getJSONObject(0)
            assertEquals("length", choice.getString("finish_reason"))
            assertEquals("assistant", choice.getJSONObject("message").getString("role"))
            assertEquals("こんにちは\nworld", choice.getJSONObject("message").getString("content"))
            assertEquals(ChatRequest(listOf(ChatMessage("system", "Be concise."), ChatMessage("user", "Écho")), 18, 0.4f, 0.8f, model), received)
        }
    }

    @Test fun streamingIsFlushedAndAConcurrentCompletionWaitsForItsTurn() {
        val gate = CompletableDeferred<Unit>()
        server { _, emit ->
            emit("First")
            gate.await()
            emit(" second")
            CompletionFinish.STOP
        }.use { s ->
            val p = s.start()
            send(p, chat, json = body.dropLast(1) + ""","stream":true}""").use { stream ->
                val reader = stream.getInputStream().bufferedReader()
                val header = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                assertTrue(header.any { it.contains("text/event-stream") })
                val chunks = generateSequence { reader.readLine() }.filter { it.startsWith("data: ") }.iterator()
                fun next() = JSONObject(chunks.next().removePrefix("data: "))
                fun choice(chunk: JSONObject) = chunk.getJSONArray("choices").getJSONObject(0)
                val first = next()
                assertEquals("chat.completion.chunk", first.getString("object"))
                assertEquals("assistant", choice(first).getJSONObject("delta").getString("role"))
                val token = next()
                assertEquals(first.getString("id"), token.getString("id"))
                assertTrue(choice(token).isNull("finish_reason"))
                assertEquals("First", choice(token).getJSONObject("delta").getString("content"))
                val queued = send(p, chat, json = body)
                try {
                    call(p, models).status(200)
                    gate.complete(Unit)
                    queued.getInputStream().bufferedReader().readText().status(200)
                } finally { queued.close() }
                assertEquals(" second", choice(next()).getJSONObject("delta").getString("content"))
                assertEquals("stop", choice(next()).getString("finish_reason"))
                assertEquals("data: [DONE]", chunks.next())
                assertFalse(chunks.hasNext())
            }
        }
    }

    @Test fun invalidOrOversizeInputsNeverReachInference() {
        val calls = AtomicInteger()
        server { _, _ -> calls.incrementAndGet(); CompletionFinish.STOP }.use { s ->
            val p = s.start()
            call(p, chat, "Authorization: Bearer wrong", body).status(401)
            call(p, "GET /v1/secret").status(404)
            call(p, "GET /v1/chat/completions").status(405)
            call(p, models, "$auth\r\n$auth").status(400)
            call(p, chat, "$auth\r\nTransfer-Encoding: chunked", body).status(400)
            call(p, chat, "$auth\r\nContent-Length: 92", body).status(400)
            call(p, chat, "$auth\r\nContent-Type: application/json\r\nContent-Length: 999999").status(413)
            call(p, chat, json = body.replace(model, "another")).status(404)
            for (invalid in listOf(
                "{", "{}","[]", body+"x", "[".repeat(5000),
                body.replace("Hello", " "), body.replace("user", "tool"),
                body.dropLast(1) + ""","tools":[]}""",
                body.dropLast(1) + ""","max_tokens":-1}""",
                body.dropLast(1) + ""","stream":"true"}""",
                body.dropLast(1) + ""","temperature":"0.7"}""",
                body.dropLast(1) + ""","n":2}""",
                body.dropLast(1) + ""","top_p":1.2}""",
                body.dropLast(1) + ""","max_tokens":4,"max_completion_tokens":8}""",
            )) {
                call(p, chat, json = invalid).status(400)
            }
            assertEquals(0, calls.get())
        }
    }

    @Test fun errorsBeforeFirstDeltaReturnJsonWithoutLeakingThePromptOrException() {
        server { _, _ -> throw ChatInputException("secret text") }.use { s ->
            val reply = call(s.start(), chat, json = body.dropLast(1) + ""","stream":true}""")
            reply.status(400)
            assertFalse(reply.contains("secret text"))
            assertTrue(reply.payload().has("error"))
        }
        server { _, _ -> error("private file path") }.use { s ->
            val reply = call(s.start(), chat, json = body)
            reply.status(500)
            assertFalse(reply.contains("private file path"))
        }
    }

    @Test fun disconnectAndStopCancelEvenBeforeFirstToken() {
        for (stop in listOf(false, true)) {
            val started = CountDownLatch(1)
            val cancelled = CountDownLatch(1)
            server { _, _ ->
                started.countDown()
                try { awaitCancellation() } finally { cancelled.countDown() }
            }.use { s ->
                val p = s.start()
                send(p, chat, json = body).use { socket ->
                    assertTrue(started.await(3, TimeUnit.SECONDS))
                    if (stop) s.close() else socket.close()
                    assertTrue(cancelled.await(3, TimeUnit.SECONDS))
                    if (stop) assertTrue(stopsAnswering(p))
                }
            }
        }
    }

    @Test fun rotationRevokesOldAndPartialRequestsWithoutChangingTheListeningPort() {
        val nextKey = "tm-new-abcdefghijklmnopqrstuvwxyz"
        server().use { s ->
            val port = s.start()
            call(port, models).status(200)
            Socket(loopback, port).use { partial ->
                partial.soTimeout = 3_000
                val preamble = "$chat HTTP/1.1\r\nHost: localhost\r\n$auth\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n\r\n"
                partial.getOutputStream().write(preamble.toByteArray())
                s.rotateKey(nextKey)
                partial.getOutputStream().write(body.toByteArray())
                partial.getInputStream().bufferedReader().readLine().status(401)
            }
            call(port, models).status(401)
            call(port, chat, json = body).status(401)
            call(port, models, "Authorization: Bearer $nextKey").status(200)
            assertTrue(runCatching { s.rotateKey(" ") }.isFailure)
            assertEquals(5L, s.requestCount)
            assertEquals(3L, s.errorCount)
        }
    }

    @Test fun errorsAfterTheFirstDeltaAreReportedInBandWithoutFakingSuccess() {
        server { _, emit ->
            emit("safe")
            error("sensitive path")
        }.use { s ->
            val reply = call(s.start(), chat, json = body.dropLast(1) + ""","stream":true}""")
            reply.status(200)
            assertTrue(reply.contains("\"error\""))
            assertTrue(reply.endsWith("data: [DONE]\n\n"))
            assertFalse(reply.contains("sensitive path"))
            assertFalse(reply.contains("\"finish_reason\":\"stop\""))
        }
    }

    @Test fun validatesInputShapeAndBounds() {
        server().use { s ->
            val port = s.start()
            call(port, chat, "$auth\r\nContent-Length: 0").status(415)
            call(port, chat, "$auth\r\nContent-Type: application/json").status(411)
            call(port, chat, "$auth\r\nTransfer_Encoding: ignored", body).status(400)
            call(port, chat, json = body.replace("Hello", "x".repeat(16_385))).status(400)
            call(port, chat, json = body.dropLast(1) + ""","max_tokens":2049}""").status(400)
            call(port, chat, json = body.dropLast(1) + ""","max_tokens":1.5}""").status(400)
            call(port, chat, json = body.replace("user", "assistant")).status(400)
            call(port, chat, json = body.replace("user", "system")).status(400)
            call(port, chat, json = body.replace("\"Hello\"", """[{"type":"image_url","image_url":{}}]""")).status(400)
            call(port, chat, json = body.replace("Hello", """a\\b \"[]{}\"/#""")).status(200)
        }
    }

    @Test fun deadlineBlocksEvenAnAuthenticatedSlowUploadAfterExpiry() {
        val firstCheck = CountDownLatch(1)
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val server = OpenAiServer(loopback, 0, key, model, isAccepting = {
            active.get().also { firstCheck.countDown() }
        }) { _, _ -> error("Should never reach inference") }
        server.use { s ->
            val port = s.start()
            Socket(loopback, port).use { partial ->
                partial.soTimeout = 3_000
                val preamble = "$chat HTTP/1.1\r\nHost: localhost\r\n$auth\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n\r\n"
                partial.getOutputStream().write(preamble.toByteArray())
                assertTrue(firstCheck.await(2, TimeUnit.SECONDS))
                active.set(false)
                partial.getOutputStream().write(body.toByteArray())
                partial.getInputStream().bufferedReader().readLine().status(503)
            }
            call(port, models).status(503)
        }
    }
}
