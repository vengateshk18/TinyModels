package com.ai.tinymodels.feature.server

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.feature.server.api.CompletionFinish
import com.ai.tinymodels.feature.server.api.OpenAiServer
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers the real HTTP entry point and a local turn sharing the exact same queue. */
class SharedServerRouteIntegrationTest {
    private val host = InetAddress.getLoopbackAddress()
    private val key = "tm-test-shared-dispatch-session"

    @Test fun apiSwitchAndLocalChatFollowTheSameAdmissionOrder() = runBlocking {
        val first = model("a")
        val second = model("b")
        val models = listOf(first, second).associateBy { it.id }
        val events = CopyOnWriteArrayList<String>()
        val releaseFirst = CompletableDeferred<Unit>()
        val route = ServerRoute(
            Any(), first, ServerTurnQueue(capacity = 6),
            load = { events += "load:${it.id}" },
        )
        ServerDispatch.install(route)
        try {
            OpenAiServer(
                host, 0, key, first.id,
                modelIds = { models.keys.toList() }, turns = route.turns,
            ) { input, emit ->
                val chosen = models.getValue(input.modelId)
                route.select(chosen)
                val prompt = input.messages.single().content
                events += "api:${chosen.id}:$prompt"
                emit("answer-${chosen.id}")
                if (chosen == first) releaseFirst.await()
                CompletionFinish.STOP
            }.use { listener ->
                val port = listener.start()
                val list = withContext(Dispatchers.IO) { getModels(port) }
                assertTrue(list.startsWith("HTTP/1.1 200 "))
                val listed = JSONObject(list.substringAfter("\r\n\r\n")).getJSONArray("data")
                assertEquals(listOf(first.id, second.id), (0 until listed.length()).map {
                    listed.getJSONObject(it).getString("id")
                })
                assertFalse(list.contains("/private"))
                assertTrue(events.isEmpty())
                request(port, first.id, "first-prompt", stream = true).use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    // A real streaming token must arrive while the first turn is still holding the runtime.
                    withContext(Dispatchers.IO) {
                        while (true) {
                            val line = checkNotNull(reader.readLine())
                            if ("answer-${first.id}" in line) break
                        }
                    }
                    val secondReply = async(Dispatchers.IO) {
                        request(port, second.id, "second-prompt").use { it.getInputStream().bufferedReader().readText() }
                    }
                    withTimeout(4_000) { ServerDispatch.state.first { it?.waiting == 1 } }
                    val local = async {
                        ServerDispatch.local(ServerTurnSource.CHAT) { active ->
                            requireNotNull(active)
                            events += "local:${active.id}"
                            active.id
                        }
                    }
                    withTimeout(4_000) { ServerDispatch.state.first { it?.waiting == 2 } }
                    assertEquals(ServerSwitchOutcome.Busy, route.trySwitch(second))
                    assertEquals(first.id, ServerDispatch.state.value?.model?.id)
                    assertEquals(listOf("api:${first.id}:first-prompt"), events.toList())
                    releaseFirst.complete(Unit)
                    assertTrue(withContext(Dispatchers.IO) { reader.readText() }.contains("[DONE]"))
                    val raw = secondReply.await()
                    assertTrue(raw.startsWith("HTTP/1.1 200 "))
                    assertEquals(second.id, JSONObject(raw.substringAfter("\r\n\r\n")).getString("model"))
                    assertFalse(raw.contains("first-prompt"))
                    assertEquals(second.id, local.await())
                    assertEquals(
                        listOf("api:${first.id}:first-prompt", "load:${second.id}",
                            "api:${second.id}:second-prompt", "local:${second.id}"),
                        events.toList(),
                    )
                }
            }
        } finally {
            releaseFirst.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    private fun getModels(port: Int): String =
        open(port, "GET /v1/models", null).use { it.getInputStream().bufferedReader().readText() }

    private fun request(port: Int, model: String, prompt: String, stream: Boolean = false): Socket {
        val payload = """{"model":"$model","messages":[{"role":"user","content":"$prompt"}],"stream":$stream}"""
        return open(port, "POST /v1/chat/completions", payload)
    }

    private fun open(port: Int, request: String, payload: String?): Socket {
        val bytes = payload?.toByteArray()
        return Socket(host, port).apply {
            soTimeout = 5_000
            val head = buildString {
                append("$request HTTP/1.1\r\nHost: localhost:$port\r\nAuthorization: Bearer $key\r\n")
                if (bytes != null) append("Content-Type: application/json\r\nContent-Length: ${bytes.size}\r\n")
                append("\r\n")
            }
            getOutputStream().apply {
                write(head.toByteArray())
                bytes?.let(::write)
                flush()
            }
        }
    }

    private fun model(name: String): ServerModel = ServerModel(
        DownloadedModelFile(
            modelId = "repo/$name",
            fileName = "$name.gguf",
            status = FileDownloadStatus.DOWNLOADED,
            sizeBytes = 100,
            localPath = "/private/$name",
            error = null,
            format = ModelFormat.GGUF,
        ),
        path = "/private/$name.gguf",
    )
}
