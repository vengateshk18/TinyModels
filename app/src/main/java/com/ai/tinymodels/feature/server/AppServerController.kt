package com.ai.tinymodels.feature.server

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** An in-process mailbox. Neither the relay credential nor client key goes into an Intent. */
internal object AppServerController {
    const val OPEN_ACTION = "com.ai.tinymodels.OPEN_SERVER"
    const val STOP_ACTION = "com.ai.tinymodels.STOP_SERVER"
    const val REQUEST_TAG = "server_request_tag"

    internal class Request(
        val tag: String,
        val model: ServerModel,
        val access: ServerAccess,
        val relayUrl: String?,
    )

    private val mutableState = MutableStateFlow<ServerState>(ServerState.Idle)
    val state = mutableState.asStateFlow()
    private val mutableStartupModel = MutableStateFlow<ServerModel?>(null)
    val startupModel = mutableStartupModel.asStateFlow()
    private var activeTag: String? = null
    private var pending: Request? = null
    private var keyUpdater: ((String) -> Unit)? = null

    @Synchronized
    fun start(context: Context, model: ServerModel, access: ServerAccess, relayUrl: String? = null): Boolean {
        if (activeTag != null || access !in serverAccessModes()) return false
        val tag = UUID.randomUUID().toString()
        require(model.id.matches(Regex("[A-Za-z0-9._-]{1,128}")))
        activeTag = tag
        pending = Request(tag, model, access, relayUrl)
        mutableStartupModel.value = model
        mutableState.value = ServerState.Starting
        return try {
            ContextCompat.startForegroundService(context, Intent(context, AppServerService::class.java)
                .putExtra(REQUEST_TAG, tag))
            true
        } catch (_: RuntimeException) {
            pending = null
            activeTag = null
            mutableState.value = ServerState.Failed(ServerFailure.START_FAILED, model)
            mutableStartupModel.value = null
            false
        }
    }

    @Synchronized
    fun stop(context: Context) {
        val hadPending = pending != null
        pending = null
        keyUpdater = null
        if (hadPending || activeTag == null) {
            activeTag = null
            mutableState.value = ServerState.Idle
            mutableStartupModel.value = null
        } else mutableState.value = ServerState.Stopping
        context.stopService(Intent(context, AppServerService::class.java))
    }

    @Synchronized
    fun claim(tag: String?): Request? =
        pending?.takeIf { it.tag == tag && it.tag == activeTag }?.also { pending = null }

    @Synchronized
    fun rotateKey() {
        val running = mutableState.value as? ServerState.Running ?: return
        val apply = keyUpdater ?: return
        val key = serverKey()
        if (runCatching { apply(key) }.isFailure) return
        mutableState.value = ServerState.Running(
            running.baseUrl, running.modelId, key, running.access, running.expiresAtElapsedMs,
        )
    }

    @Synchronized
    fun connecting(tag: String) {
        if (activeTag == tag && mutableState.value != ServerState.Stopping) mutableState.value = ServerState.Connecting
    }

    @Synchronized
    fun stopping(tag: String) {
        if (activeTag == tag) {
            keyUpdater = null
            mutableState.value = ServerState.Stopping
        }
    }

    suspend fun testConnection(): Boolean = withContext(Dispatchers.IO) {
        val running = state.value as? ServerState.Running ?: return@withContext false
        val uri = java.net.URI(running.baseUrl + "/models")
        val ok = try {
            if (uri.scheme == "https") {
                val connection = uri.toURL().openConnection(java.net.Proxy.NO_PROXY) as javax.net.ssl.HttpsURLConnection
                try {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 2_000
                    connection.readTimeout = 3_000
                    connection.setRequestProperty("Authorization", "Bearer " + running.apiKey)
                    connection.responseCode == 200
                } finally {
                    connection.disconnect()
                }
            } else if (uri.scheme == "http") {
                java.net.Socket().use { socket ->
                    socket.connect(java.net.InetSocketAddress(uri.host, uri.port), 2_000)
                    socket.soTimeout = 3_000
                    val request = "GET ${uri.rawPath} HTTP/1.1\r\nHost: ${uri.host}:${uri.port}\r\nAuthorization: Bearer ${running.apiKey}\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().apply { write(request.toByteArray(Charsets.US_ASCII)); flush() }
                    val prefix = ByteArray(12).also { java.io.DataInputStream(socket.getInputStream()).readFully(it) }
                    val status = prefix.toString(Charsets.US_ASCII)
                    status == "HTTP/1.1 200"
                }
            } else false
        } catch (_: java.io.IOException) {
            false
        }
        val now = state.value as? ServerState.Running
        ok && now?.baseUrl == running.baseUrl && now.apiKey == running.apiKey
    }

    @Synchronized
    fun publish(tag: String, state: ServerState.Running, rotate: (String) -> Unit): Boolean {
        if (activeTag != tag || mutableState.value == ServerState.Stopping) return false
        keyUpdater = rotate
        mutableState.value = state
        mutableStartupModel.value = null
        return true
    }

    @Synchronized
    fun modelChanged(tag: String, model: ServerModel?) {
        val running = mutableState.value as? ServerState.Running ?: return
        if (activeTag != tag || running.modelId == model?.id.orEmpty()) return
        mutableState.value = ServerState.Running(
            running.baseUrl, model?.id.orEmpty(), running.apiKey, running.access, running.expiresAtElapsedMs
        )
    }

    @Synchronized
    fun ended(tag: String?, failure: ServerFailure? = null) {
        if (tag == null || activeTag != tag) return
        pending = null
        activeTag = null
        keyUpdater = null
        mutableState.value = failure?.let { ServerState.Failed(it, mutableStartupModel.value) } ?: ServerState.Idle
        mutableStartupModel.value = null
    }
}
