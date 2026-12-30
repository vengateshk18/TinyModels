package com.ai.tinymodels.feature.server.api

import java.net.InetAddress
import java.net.Socket
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What clients of other AI servers send, over a real connection. */
class ServerAbilitiesTest {
    private val loopback = InetAddress.getByName("127.0.0.1")
    private val key = "tm-test-abcdefghijklmnopqrstuvwxyz"

    private fun post(port: Int, path: String, json: String): String = Socket(loopback, port).use { socket ->
        socket.soTimeout = 6_000
        val body = json.toByteArray()
        socket.getOutputStream().apply {
            write("POST $path HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer $key\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray())
            write(body); flush()
        }
        socket.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
    }

    private fun status(reply: String) = reply.substringAfter(' ').take(3).toInt()
    private fun OpenAiServer.chat(json: String) = use { status(post(it.start(), "/v1/chat/completions", json)) }
    private fun server() = OpenAiServer(loopback, 0, key, "tiny") { _, emit -> emit("Hi"); CompletionFinish.STOP }

    @Test fun `a photo is accepted`() {
        val photo = Base64.getEncoder().encodeToString(ByteArray(200_000) { 7 })
        assertEquals(200, server().chat("""{"model":"tiny","messages":[{"role":"user","content":[{"type":"text","text":"What is this?"},{"type":"image_url","image_url":{"url":"data:image/png;base64,$photo"}}]}]}"""))
    }

    @Test fun `tools and thinking are accepted`() {
        assertEquals(200, server().chat("""{"model":"tiny","reasoning_effort":"low","tool_choice":"auto","tools":[{"type":"function","function":{"name":"weather","description":"Weather in a city","parameters":{"type":"object","properties":{"city":{"type":"string"}},"required":["city"]}}}],"messages":[{"role":"user","content":"Rain?"}]}"""))
    }

    @Test fun `a tool result continues the talk`() {
        assertEquals(200, server().chat("""{"model":"tiny","messages":[{"role":"user","content":"Rain?"},{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"weather","arguments":"{\"city\":\"Chennai\"}"}}]},{"role":"tool","tool_call_id":"c1","content":"sunny"}]}"""))
    }

    @Test fun `images, speech and embeddings have their own addresses`() {
        for ((path, json) in listOf(
            "/v1/images/generations" to """{"model":"x","prompt":"a cat"}""", "/v1/audio/speech" to """{"model":"x","input":"Hello","voice":"alloy"}""",
            "/v1/embeddings" to """{"model":"x","input":"Hello"}"""
        )) server().use {
            val reply = post(it.start(), path, json)
            assertTrue("$path: ${reply.take(300)}", JSONObject(reply.substringAfter("\r\n\r\n")).getJSONObject("error").getString("code") != "not_found")
        }
    }

    private val turns = mutableListOf<String>()
    private val engines = object : ServerExtras {
        override suspend fun models() = listOf(ExtraModel("sdxs", "image"))
        override suspend fun paint(call: PictureCall): List<ByteArray> { turns += "$call"; return List(call.count) { byteArrayOf(1, 2, 3) } }
        override suspend fun speak(call: SpeechCall): ByteArray { turns += "$call"; return byteArrayOf(9, -128, 127) }
        override suspend fun embed(call: EmbeddingCall) = call.texts.map { floatArrayOf(.5f, -1f) }
    }
    private fun extras() = OpenAiServer(loopback, 0, key, "tiny", extras = engines) { _, _ -> CompletionFinish.STOP }
    private fun json(reply: String) = JSONObject(reply.substringAfter("\r\n\r\n"))

    @Test fun `a client gets its pictures`() = extras().use {
        val made = json(post(it.start(), "/v1/images/generations", """{"model":"sdxs","prompt":"a cat","n":2,"size":"512x512","seed":7}"""))
        assertEquals(2, made.getJSONArray("data").length())
        assertEquals("AQID", made.getJSONArray("data").getJSONObject(0).getString("b64_json"))
        assertTrue(turns.single().contains("width=512"))
    }

    @Test fun `speech is sent as sound, byte for byte`() = extras().use {
        val reply = post(it.start(), "/v1/audio/speech", """{"model":"tts-1","input":"Hello","voice":"onyx"}""")
        assertTrue(reply, reply.contains("Content-Type: audio/wav\r\n"))
        assertEquals(listOf(9, 128, 127), reply.substringAfter("\r\n\r\n").map { c -> c.code })
        assertEquals("M3 is the eighth voice", true, turns.single().contains("speaker=7"))
    }

    @Test fun `texts become vectors`() = extras().use {
        val port = it.start()
        val made = json(post(port, "/v1/embeddings", """{"model":"document-search","input":["a","b"]}""")).getJSONArray("data")
        assertEquals(1, made.getJSONObject(1).getInt("index"))
        assertEquals(-1.0, made.getJSONObject(1).getJSONArray("embedding").getDouble(1), .0)
        assertEquals("AAAAPwAAgL8=", json(post(port, "/v1/embeddings", """{"model":"x","input":"a","encoding_format":"base64"}""")).getJSONArray("data").getJSONObject(0).getString("embedding"))
    }

    @Test fun `wrong requests are refused before any engine runs`() = extras().use {
        val port = it.start()
        for ((path, body) in listOf(
            "/v1/images/generations" to """{"model":"sdxs","prompt":""}""", "/v1/images/generations" to """{"model":"sdxs","prompt":"a","n":9}""",
            "/v1/images/generations" to """{"model":"sdxs","prompt":"a","response_format":"url"}""", "/v1/audio/speech" to """{"model":"x","input":"a","voice":"nobody"}""",
            "/v1/audio/speech" to """{"model":"x","input":"a","response_format":"mp3"}""", "/v1/embeddings" to """{"model":"x","input":[]}"""
        )) assertEquals("$path $body", 400, status(post(port, path, body)))
        assertTrue(turns.isEmpty())
    }

    @Test fun `a tool call and thinking reach the client`() {
        val server = OpenAiServer(loopback, 0, key, "tiny") { request, sink ->
            assertEquals("integer", request.tools.single().parameters.single().type)
            sink.thinking("Hm"); sink.tool("add", JSONObject().put("a", 2)); CompletionFinish.TOOL_CALLS
        }
        val ask = """"model":"tiny","reasoning_effort":"high","tools":[{"type":"function","function":{"name":"add","parameters":{"type":"object","properties":{"a":{"type":"integer"}}}}}],"messages":[{"role":"user","content":"2?"}]"""
        server.use {
            val port = it.start()
            val choice = json(post(port, "/v1/chat/completions", "{$ask}")).getJSONArray("choices").getJSONObject(0)
            assertEquals("tool_calls", choice.getString("finish_reason"))
            val message = choice.getJSONObject("message")
            assertEquals("Hm", message.getString("reasoning_content"))
            assertEquals("""{"a":2}""", message.getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function").getString("arguments"))
            val stream = post(port, "/v1/chat/completions", """{"stream":true,$ask}""")
            assertTrue(stream, stream.contains("\"index\":0") && stream.contains("\"finish_reason\":\"tool_calls\"") && stream.contains("[DONE]"))
        }
    }

    @Test fun `a photo is never fetched from an address`() {
        assertEquals(400, server().chat("""{"model":"tiny","messages":[{"role":"user","content":[{"type":"image_url","image_url":{"url":"http://192.168.1.1/x.png"}}]}]}"""))
    }

    @Test fun `only chats may be large and only with the right key`() = server().use {
        val port = it.start()
        val big = "x".repeat(100_000)
        fun ask(path: String, auth: String) = Socket(loopback, port).use { socket ->
            socket.soTimeout = 6_000
            socket.getOutputStream().apply { write("POST $path HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer $auth\r\nContent-Type: application/json\r\nContent-Length: ${big.length}\r\n\r\n".toByteArray()); flush() }
            status(socket.getInputStream().bufferedReader().readLine())
        }
        assertEquals(413, ask("/v1/embeddings", key))
        assertEquals(401, ask("/v1/chat/completions", "wrong"))
    }
}
