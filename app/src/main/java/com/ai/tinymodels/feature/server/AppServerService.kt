package com.ai.tinymodels.feature.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.core.inference.runtime.ChatTurn
import com.ai.tinymodels.core.inference.runtime.SessionRequest
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.SamplerSettings
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.feature.server.api.ApiError
import com.ai.tinymodels.feature.server.api.unknownModel
import com.ai.tinymodels.feature.server.api.ChatInputException
import com.ai.tinymodels.feature.server.api.ChatRequest
import com.ai.tinymodels.feature.server.api.CompletionFinish
import com.ai.tinymodels.feature.server.api.OpenAiServer
import com.ai.tinymodels.feature.server.relay.PersonalRelay
import com.ai.tinymodels.feature.startup.appEntryIntent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** User-started, non-exported, non-sticky sharing. No persistent enable switch. */
@AndroidEntryPoint
class AppServerService : Service() {
    @Inject lateinit var modelManager: ModelManager
    @Inject lateinit var models: ModelRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null
    private var listener: OpenAiServer? = null
    private var relay: PersonalRelay? = null
    private var runningTag: String? = null
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
        if (status >= PowerManager.THERMAL_STATUS_SEVERE) stopSelf()
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(PowerManager::class.java).addThermalStatusListener(mainExecutor, thermalListener)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val requestedTag = intent?.getStringExtra(AppServerController.REQUEST_TAG)
        if (intent?.action == AppServerController.STOP_ACTION) {
            if (requestedTag == runningTag || task == null) stopSelf()
            return START_NOT_STICKY
        }
        if (task != null) return START_NOT_STICKY
        val request = AppServerController.claim(requestedTag)
        if (request == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        runningTag = request.tag
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(request.tag),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        } catch (_: RuntimeException) {
            AppServerController.ended(request.tag, ServerFailure.START_FAILED)
            stopSelf()
            return START_NOT_STICKY
        }
        task = scope.launch { share(request) }
        return START_NOT_STICKY
    }

    private suspend fun share(request: AppServerController.Request) {
        val owner = Any()
        var failure: ServerFailure? = null
        var reserved = false
        var installedRoute: ServerRoute? = null
        try {
            if (request.access !in serverAccessModes()) throw Rejected(ServerFailure.START_FAILED)
            val wifi = if (request.access == ServerAccess.WIFI) {
                wifiAddress() ?: throw Rejected(ServerFailure.NO_WIFI)
            } else null
            val address = wifi?.second ?: InetAddress.getByName("127.0.0.1")
            if (request.access == ServerAccess.INTERNET && request.relayUrl.isNullOrBlank()) {
                throw Rejected(ServerFailure.RELAY_FAILED)
            }
            val file = withContext(Dispatchers.IO) { registeredModel(request.model) }
            reserved = modelManager.reserveForAppServer(owner)
            if (!reserved) throw Rejected(ServerFailure.MODEL_BUSY)
            val loaded = withTimeout(STARTUP_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    modelManager.loadForAppServer(request.model.file.modelId, file, owner)
                }
            }
            if (loaded !is AppResult.Success) throw Rejected(ServerFailure.MODEL_UNAVAILABLE)

            val route = ServerRoute(owner, request.model, ServerTurnQueue(), switchScope = scope) { target ->
                try {
                    withTimeout(STARTUP_TIMEOUT_MS) {
                        withContext(Dispatchers.IO) {
                            val targetFile = registeredModel(target)
                            if (modelManager.loadForAppServer(target.file.modelId, targetFile, owner) !is AppResult.Success) {
                                throw ServerModelUnavailable()
                            }
                        }
                    }
                } catch (failure: Exception) {
                    // Includes cancellation after successful native initialization but before
                    // the caller can publish it. Never leave hidden resident weights behind.
                    withContext(NonCancellable + Dispatchers.IO) { modelManager.dropServerWeights(owner) }
                    if (failure is CancellationException && failure !is TimeoutCancellationException) throw failure
                    throw ServerModelUnavailable()
                }
            }
            route.onModelChange = { AppServerController.modelChanged(request.tag, it) }
            installedRoute = route
            AppServerController.connecting(request.tag)
            val key = serverKey()
            val expires = SystemClock.elapsedRealtime() + SESSION_DURATION_MS
            suspend fun catalog() = withContext(Dispatchers.IO) {
                serverCatalog(models.observeDownloadedFiles().first(), includePresentation = false)
            }
            val server = OpenAiServer(address, 0, key, request.model.id,
                isAccepting = { SystemClock.elapsedRealtime() < expires && (wifi == null || wifiAddress() == wifi) },
                modelIds = { catalog().map { it.id } }, turns = route.turns) { input, emit ->
                val registered = catalog().firstOrNull { it.id == input.modelId } ?: unknownModel()
                val target = withContext(Dispatchers.IO) { registered.withDownloadedMetadata() }
                try { route.select(target) } catch (_: ServerModelUnavailable) {
                    throw ApiError(503, "model_unavailable", "The selected model could not be loaded.")
                }
                val contextTokens = modelManager.activeMaxNumTokens ?: throw ServerModelUnavailable()
                generate(File(target.path), owner, contextTokens, input, emit) { SystemClock.elapsedRealtime() < expires }
            }
            listener = server
            val port = withContext(Dispatchers.IO) { server.start() }
            val bridge = if (request.access == ServerAccess.INTERNET) PersonalRelay() else null
            relay = bridge
            val baseUrl = if (bridge == null) "http://${address.hostAddress}:$port/v1"
                else try {
                    withTimeout(20_000) { bridge.connect(requireNotNull(request.relayUrl), port) }
                } catch (_: TimeoutCancellationException) {
                    throw Rejected(ServerFailure.RELAY_FAILED)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    throw Rejected(ServerFailure.RELAY_FAILED)
                }
            ServerDispatch.install(route)
            if (!AppServerController.publish(request.tag, ServerState.Running(
                    baseUrl, route.snapshot().model?.id.orEmpty(), key, request.access, expires,
                ), server::rotateKey)) return

            val relayClosed = bridge?.let {
                withTimeoutOrNull((expires - SystemClock.elapsedRealtime()).coerceAtLeast(0L)) { it.awaitClosed(); true } ?: false
            }
            if (relayClosed == true && expires - SystemClock.elapsedRealtime() > 5_000) {
                throw Rejected(ServerFailure.RELAY_FAILED)
            }
            if (bridge == null) {
                while (SystemClock.elapsedRealtime() < expires) {
                    if (wifi != null && wifiAddress() != wifi) throw Rejected(ServerFailure.NO_WIFI)
                    delay(if (wifi != null) 2_000L else (expires - SystemClock.elapsedRealtime()).coerceAtLeast(1))
                }
            }
        } catch (_: TimeoutCancellationException) {
            failure = ServerFailure.START_FAILED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rejected: Rejected) {
            failure = rejected.reason
        } catch (_: Exception) {
            // Never log a vendor error containing prompt text, local paths, credentials or a relay URL.
            failure = ServerFailure.START_FAILED
        } finally {
            AppServerController.stopping(request.tag)
            finishServerSession(
                closeTransport = { installedRoute?.close(); closeTransports() },
                releaseEngine = {
                    installedRoute?.turns?.awaitDrained()
                    if (reserved) withContext(Dispatchers.IO) {
                        runCatching { modelManager.releaseAppServer(owner) }
                    }
                },
                publishStopped = {
                    installedRoute?.let(ServerDispatch::remove)
                    AppServerController.ended(request.tag, failure)
                    stopSelf()
                },
            )
        }
    }

    private suspend fun registeredModel(model: ServerModel): File {
        val canonical = File(model.path).canonicalFile
        val registered = models.observeDownloadedFiles().first().any {
            it.modelId == model.file.modelId && it.fileName == model.file.fileName &&
                it.status == FileDownloadStatus.DOWNLOADED &&
                it.localPath?.let { directory ->
                    File(directory, it.fileName.substringAfterLast('/')).canonicalFile
                } == canonical
        }
        if (!registered || !canonical.isFile || !canonical.canRead() ||
            canonical.extension.lowercase() !in setOf("gguf", "litertlm")) {
            throw Rejected(ServerFailure.MODEL_UNAVAILABLE)
        }
        return canonical
    }

    private suspend fun generate(
        file: File,
        owner: Any,
        context: Int,
        input: ChatRequest,
        emit: suspend (String) -> Unit,
        isActive: () -> Boolean,
    ): CompletionFinish {
        if (!isActive()) throw CancellationException("Server session expired")
        if (file.extension.equals("gguf", ignoreCase = true) &&
            (input.temperature != null || input.topP != null)) {
            throw ChatInputException("This GGUF backend does not expose per-request temperature or top_p.")
        }
        val output = serverOutputLimit(input.maxTokens, context)
        if (!serverPromptFits(input.messages.map { it.content }, context, output)) {
            throw ChatInputException("The messages exceed this model's supported context for App Server.")
        }
        val final = input.messages.last()
        val system = input.messages.takeWhile { it.role == "system" || it.role == "developer" }
        val history = input.messages.drop(system.size).dropLast(1).map {
            ChatTurn(if (it.role == "assistant") ChatTurn.Role.ASSISTANT else ChatTurn.Role.USER, it.content)
        }
        val plan = SessionRequest(
            maxContextTokens = context,
            systemInstruction = system.takeIf { it.isNotEmpty() }?.joinToString("\n\n") { it.content },
            history = history,
            sampler = SamplerSettings(
                temperature = input.temperature?.toDouble() ?: 0.7,
                topP = input.topP?.toDouble() ?: 0.95,
            ),
            modelName = file.name,
            maxOutputTokens = output,
        )
        val power = getSystemService(PowerManager::class.java)
        val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TinyModels:AppServerDecode")
        wake.setReferenceCounted(false)
        wake.acquire(185_000)
        try {
            return modelManager.withAppServerSession(plan, expectedModelFile = file, owner = owner) { session ->
                if (!isActive()) throw CancellationException("Server session expired")
                var sent = ""
                session.send(final.content).collect { piece ->
                    if (!isActive()) throw CancellationException("Server session expired")
                    val delta = serverDelta(sent, piece.answer)
                    if (delta.isNotEmpty()) {
                        emit(delta)
                        sent += delta
                    }
                }
                // The current runtimes bound native generation; use their stream's
                // normal completion unless a runtime reports a reliable length reason.
                CompletionFinish.STOP
            }
        } finally {
            if (wake.isHeld) wake.release()
        }
    }

    private fun wifiAddress(): Pair<Network, Inet4Address>? {
        val manager = getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return manager.allNetworks.firstNotNullOfOrNull { network ->
            val caps = manager.getNetworkCapabilities(network)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return@firstNotNullOfOrNull null
            val ip = manager.getLinkProperties(network)?.linkAddresses
                ?.map { it.address }?.filterIsInstance<Inet4Address>()
                ?.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isAnyLocalAddress }
            ip?.let { network to it }
        }
    }

    private fun notification(tag: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        val title = getString(R.string.server_title)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, title, NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 1,
            appEntryIntent(this).setAction(AppServerController.OPEN_ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 2,
            Intent(this, AppServerService::class.java).setAction(AppServerController.STOP_ACTION)
                .putExtra(AppServerController.REQUEST_TAG, tag),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(getString(R.string.server_notification_active))
            .setContentIntent(open)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, getString(R.string.server_stop), stop)
            .build()
    }

    private fun closeTransports() {
        runCatching { listener?.close() }
        listener = null
        runCatching { relay?.close() }
        relay = null
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        getSystemService(PowerManager::class.java).removeThermalStatusListener(thermalListener)
        closeTransports()
        scope.cancel()
        if (task == null) AppServerController.ended(runningTag)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private class Rejected(val reason: ServerFailure) : Exception()

    private companion object {
        const val STARTUP_TIMEOUT_MS = 120_000L
        const val SESSION_DURATION_MS = 30 * 60_000L
        const val CHANNEL_ID = "app_server"
        const val NOTIFICATION_ID = 48021
    }
}
