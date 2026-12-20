package com.ai.tinymodels.feature.server

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.MainActivity
import com.ai.tinymodels.core.database.TinyModelsDatabase
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicit ADB opt-in. Uses existing debug model weights and writes no conversations or files. */
class ServerRealModelSmokeTest {
    @Test
    fun runsTwoRealModelsAndRotatesTheKeyOnLoopback() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val context = instrumentation.targetContext
        assumeTrue(context.packageName == "com.ai.tinymodels.debug" && args.getString("realServerSmoke") == "true")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val catalog = withContext(Dispatchers.IO) { downloaded(context) }
            val first = catalog.getOrNull(0) ?: error("A downloaded debug model is required")
            val second = catalog.getOrNull(1) ?: error("A second downloaded debug model is required")
            check(AppServerController.state.value == ServerState.Idle || AppServerController.state.value is ServerState.Failed)
            scenario.onActivity { assertTrue("loopback start request", AppServerController.start(it, first, ServerAccess.PHONE)) }
            try {
                val running = withTimeout(60_000) { AppServerController.state.first {
                    it is ServerState.Running || it is ServerState.Failed
                } } as? ServerState.Running ?: error("The real server failed to start")
                val base = URI(running.baseUrl)
                assertEquals("127.0.0.1", base.host)
                val list = request(base, "GET", "/models", running.apiKey)
                assertEquals(200, list.first)
                val rows = JSONObject(list.second).getJSONArray("data")
                val ids = (0 until rows.length()).map { rows.getJSONObject(it).getString("id") }
                assertTrue("registered models are visible", first.id in ids && second.id in ids)
                assertEquals(200, request(base, "GET", "/models/${first.id}", running.apiKey).first)

                val one = completion(base, first.id, running.apiKey)
                assertEquals(200, one.first)
                assertEquals(first.id, JSONObject(one.second).getString("model"))
                val stream = completion(base, second.id, running.apiKey, stream = true)
                assertEquals(200, stream.first)
                val streamRows = stream.second.lineSequence().filter { it.startsWith("data: {") }
                    .map { JSONObject(it.substringAfter("data: ")) }.toList()
                assertTrue("real streaming returned text and terminated", streamRows.size >= 3 &&
                    stream.second.contains("data: [DONE]") && streamRows.none { it.has("error") })
                assertTrue("stream labels the loaded model", streamRows.all { it.getString("model") == second.id })
                assertEquals(second.id, ServerDispatch.state.value?.model?.id)
                assertEquals(first.id, when (ServerDispatch.switch(first)) {
                    ServerSwitchOutcome.Success -> ServerDispatch.state.value?.model?.id
                    else -> null
                })

                scenario.onActivity { AppServerController.rotateKey() }
                val rotated = AppServerController.state.value as ServerState.Running
                assertEquals(401, request(base, "GET", "/models", running.apiKey).first)
                assertEquals(200, request(base, "GET", "/models", rotated.apiKey).first)
            } finally {
                scenario.onActivity { AppServerController.stop(it) }
                withTimeout(20_000) { AppServerController.state.first { it == ServerState.Idle || it is ServerState.Failed } }
            }
        }
        assertEquals(null, ServerDispatch.state.value)
    }

    /** A host client sends an SSE request over Wi-Fi while a real Chat Room turn is submitted on the phone. */
    @Test
    fun observesExternalWifiStreamThenQueuedChatRoomTurn() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(context.packageName == "com.ai.tinymodels.debug" &&
            InstrumentationRegistry.getArguments().getString("realParallelWifi") == "true")
        val handshake = File(context.cacheDir, "server-parallel-smoke.json")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val catalog = withContext(Dispatchers.IO) { downloaded(context) }
            val model = catalog.firstOrNull { it.file.fileName.contains("SmolLM2", ignoreCase = true) }
                ?: catalog.firstOrNull() ?: error("Download a small text model in debug first")
            check(AppServerController.state.value == ServerState.Idle || AppServerController.state.value is ServerState.Failed)
            try {
                scenario.onActivity { assertTrue("Internet is disabled", !AppServerController.start(it, model, ServerAccess.INTERNET)) }
                scenario.onActivity { assertTrue("Wi-Fi start request", AppServerController.start(it, model, ServerAccess.WIFI)) }
                val running = withTimeout(60_000) { AppServerController.state.first {
                    it is ServerState.Running || it is ServerState.Failed
                } } as? ServerState.Running ?: error("Wi-Fi server did not start")
                // Non-exported app cache; host can read it only with run-as on this debug package.
                // Never print the temporary API key. Stop sharing and remove the file even on test failure.
                handshake.writeText(JSONObject().put("base", running.baseUrl).put("model", model.id)
                    .put("key", running.apiKey).toString())
                withTimeout(180_000) { ServerDispatch.state.first { it?.active == ServerTurnSource.API && it.waiting >= 1 } }
                withTimeout(90_000) { ServerDispatch.state.first { it?.active == ServerTurnSource.CHAT } }
                withTimeout(90_000) { ServerDispatch.state.first { it != null && it.active == null && it.waiting == 0 } }
            } finally {
                handshake.delete()
                scenario.onActivity { AppServerController.stop(it) }
                withTimeout(30_000) { AppServerController.state.first { it == ServerState.Idle || it is ServerState.Failed } }
            }
        }
        assertEquals(null, ServerDispatch.state.value)
    }

    private fun downloaded(context: Context): List<ServerModel> {
        val path = context.getDatabasePath(TinyModelsDatabase.NAME)
        val rows = SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery(
                "SELECT modelId,fileName,localPath,sizeBytes,isImported FROM model_files WHERE status=? ORDER BY sizeBytes",
                arrayOf(FileDownloadStatus.DOWNLOADED.name),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) add(DownloadedModelFile(
                        modelId = c.getString(0), fileName = c.getString(1), localPath = c.getString(2),
                        sizeBytes = c.getLong(3), isImported = c.getInt(4) != 0, error = null,
                        status = FileDownloadStatus.DOWNLOADED, format = ModelFormat.fromFileName(c.getString(1)),
                    ))
                }
            }
        }
        return serverCatalog(rows).sortedBy { it.file.sizeBytes }
    }

    private suspend fun completion(base: URI, model: String, key: String, stream: Boolean = false) =
        request(base, "POST", "/chat/completions", key,
            JSONObject().put("model", model).put("max_tokens", 16).put("stream", stream)
                .put("messages", JSONArray().put(JSONObject().put("role", "user")
                    .put("content", "Reply with one short greeting."))).toString())

    private suspend fun request(base: URI, method: String, endpoint: String, key: String, body: String? = null) =
        withContext(Dispatchers.IO) {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(base.host, base.port), 4_000)
                socket.soTimeout = 75_000
                val bytes = body?.toByteArray(Charsets.UTF_8)
                val header = buildString {
                    append("$method ${base.path}$endpoint HTTP/1.1\r\nHost: ${base.host}:${base.port}\r\n")
                    append("Authorization: Bearer $key\r\nConnection: close\r\n")
                    if (bytes != null) append("Content-Type: application/json\r\nContent-Length: ${bytes.size}\r\n")
                    append("\r\n")
                }
                socket.getOutputStream().apply {
                    write(header.toByteArray(Charsets.US_ASCII))
                    if (bytes != null) write(bytes)
                    flush()
                }
                val wire = socket.getInputStream().bufferedReader().readText()
                wire.substringBefore("\r\n").split(' ')[1].toInt() to wire.substringAfter("\r\n\r\n")
            }
        }
}
