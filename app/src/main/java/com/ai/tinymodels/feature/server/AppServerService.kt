package com.ai.tinymodels.feature.server

import com.ai.tinymodels.domain.model.ThinkingMode
import kotlinx.coroutines.flow.flow
import com.ai.tinymodels.feature.server.api.ChatMessage
import com.ai.tinymodels.feature.chat.util.ImageAttachmentProcessor
import com.ai.tinymodels.core.inference.runtime.ContextBudgetExceededException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.coroutineScope
import android.net.wifi.WifiManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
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
import com.ai.tinymodels.feature.server.api.ChatSink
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
    @Inject internal lateinit var extras: AppServerExtras

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null
    private var listener: OpenAiServer? = null
    private var relay: PersonalRelay? = null
    private var runningTag: String? = null
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
        if (status >= PowerManager.THERMAL_STATUS_SEVERE) stopBecause(ServerFailure.TOO_HOT)
    }

    /** Why the phone itself had to end the session, so the screen can say so. */
    private var forced: ServerFailure? = null
    private var timeUp = false
    private var awake: PowerManager.WakeLock? = null
    private var wifiAwake: WifiManager.WifiLock? = null

    private fun stopBecause(reason: ServerFailure) {
        forced = reason
        stopSelf()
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
        scope.launch {
            AppServerController.state.map { (it as? ServerState.Running)?.clock }.distinctUntilChanged().filterNotNull().collect {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(request.tag, it))
            }
        }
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
            val address = wifi?.address ?: InetAddress.getByName("127.0.0.1")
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

            val route = ServerRoute(
                owner, request.model, ServerTurnQueue(), switchScope = scope,
                loan = EngineLoan({ modelManager.lendServerEngine(owner) }, { modelManager.takeServerEngineBack(owner) })
            ) { target ->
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
            // Nothing is answered after the end, even if the phone was asleep when the time came.
            fun inTime() = (AppServerController.state.value as? ServerState.Running)?.clock?.over(SystemClock.elapsedRealtime()) != true
            suspend fun catalog() = withContext(Dispatchers.IO) {
                serverCatalog(models.observeDownloadedFiles().first(), includePresentation = false)
            }
            val server = OpenAiServer(address, 0, key, request.model.id,
                isAccepting = { inTime() && (wifi == null || wifiAddress() == wifi) },
                modelIds = { catalog().map { it.id } }, turns = route.turns, extras = extras.of(route)) { input, emit ->
                val registered = catalog().firstOrNull { it.id == input.modelId } ?: unknownModel()
                val target = withContext(Dispatchers.IO) { registered.withDownloadedMetadata() }
                try { route.select(target) } catch (_: ServerModelUnavailable) {
                    throw ApiError(503, "model_unavailable", "The selected model could not be loaded.")
                }
                val contextTokens = modelManager.activeMaxNumTokens ?: throw ServerModelUnavailable()
                generate(File(target.path), owner, contextTokens, input, emit, ::inTime)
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
                    baseUrl, route.snapshot().model?.id.orEmpty(), key, request.access,
                    ServerClock(SystemClock.elapsedRealtime(), request.minutes),
                ), server::rotateKey)) return

            if (wifi != null) stayReachable()
            serveUntilOver(request.tag, wifi, bridge)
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
                    AppServerController.ended(request.tag, failure ?: forced, timeUp)
                    stopSelf()
                },
            )
        }
    }

    /** Returns when the time is up. Losing the Wi-Fi for longer than a moment ends the session with an error. */
    private suspend fun serveUntilOver(tag: String, wifi: HomeWifi?, bridge: PersonalRelay?) = coroutineScope {
        val relayClosed = bridge?.let { launch { it.awaitClosed() } }
        var lostAt: Long? = null
        try {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val clock = (AppServerController.state.value as? ServerState.Running)?.clock ?: return@coroutineScope
                if (clock.over(now)) {
                    timeUp = true
                    return@coroutineScope
                }
                if (relayClosed?.isCompleted == true) throw Rejected(ServerFailure.RELAY_FAILED)
                if (wifi != null) {
                    if (wifiAddress() == wifi) lostAt = null
                    else if (lostAt == null) lostAt = now
                    else if (now - lostAt > WIFI_BREAK_MS) throw Rejected(ServerFailure.NO_WIFI)
                    AppServerController.wifiLost(tag, lostAt != null)
                }
                val pause = minOf(if (wifi != null || bridge != null) 2_000L else 60_000L, clock.left(now) ?: Long.MAX_VALUE)
                // A new limit is noticed at once.
                withTimeoutOrNull(pause.coerceAtLeast(1)) {
                    AppServerController.state.first { (it as? ServerState.Running)?.clock != clock }
                }
            }
        } finally {
            relayClosed?.cancel()
        }
    }

    /** Other devices can only reach a phone whose processor and Wi-Fi stay on while its screen is off. */
    private fun stayReachable() {
        awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TinyModels:AppServer")
            .apply { setReferenceCounted(false); acquire(ServerLimit.LONGEST * 60_000L) }
        @Suppress("DEPRECATION")
        wifiAwake = getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "TinyModels:AppServer")
            .apply { setReferenceCounted(false); acquire() }
    }

    private fun letSleep() {
        awake?.takeIf { it.isHeld }?.release()
        awake = null
        wifiAwake?.takeIf { it.isHeld }?.release()
        wifiAwake = null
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
        emit: ChatSink,
        isActive: () -> Boolean,
    ): CompletionFinish {
        if (!isActive()) throw CancellationException("Server session expired")
        val output = serverOutputLimit(input.maxTokens, context)
        if (!serverPromptFits(input.messages.map { it.content }, context, output)) {
            throw ApiError(400, "context_length_exceeded", "The messages are longer than this model can read.")
        }
        val photos = input.messages.any { it.photos.isNotEmpty() }
        if (photos && !modelManager.isVisionModelLoaded) throw ApiError(400, "photos_not_supported", "This model cannot look at photos.")
        if (input.tools.isNotEmpty() && !modelManager.activeRuntimeSupportsTools) throw ApiError(400, "tools_not_supported", "This model cannot use tools.")
        val folder = File(cacheDir, "server-photos")
        // One request at a time gets here, so anything left over is from an ended process.
        if (folder.exists()) withContext(Dispatchers.IO) { folder.deleteRecursively() }
        val paths = if (photos) withContext(Dispatchers.IO) { input.messages.map { savePhotos(it, folder) } } else input.messages.map { emptyList() }
        val final = input.messages.last()
        val system = input.messages.takeWhile { it.role == "system" || it.role == "developer" }
        val history = input.messages.zip(paths).drop(system.size).dropLast(1).map { (it, images) ->
            ChatTurn(if (it.role == "assistant") ChatTurn.Role.ASSISTANT else ChatTurn.Role.USER, it.content, images)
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
            thinkingMode = if (input.thinking) ThinkingMode.THINKING else ThinkingMode.ANSWER_ONLY,
        )
        val power = getSystemService(PowerManager::class.java)
        val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TinyModels:AppServerDecode")
        wake.setReferenceCounted(false)
        wake.acquire(185_000)
        try {
            return answerClient(input.tools, input.thinking, emit) { tools ->
                flow {
                    modelManager.withAppServerSession(plan.copy(tools = tools), expectedModelFile = file, owner = owner) { session ->
                        session.send(final.content, paths.last()).collect { piece ->
                            if (!isActive()) throw CancellationException("Server session expired")
                            emit(piece)
                        }
                    }
                }
            }
        } catch (_: ContextBudgetExceededException) {
            throw ApiError(400, "context_length_exceeded", "The messages are longer than this model can read.")
        } finally {
            if (wake.isHeld) wake.release()
            if (photos) withContext(NonCancellable + Dispatchers.IO) { folder.deleteRecursively() }
        }
    }

    /** Turned upright and made smaller like photos in a chat. They are deleted when the reply is done. */
    private fun savePhotos(message: ChatMessage, folder: File): List<String> = message.photos.map { photo ->
        val jpeg = ImageAttachmentProcessor.decodeAndProcess(photo.toByteArray()) ?: throw ApiError(400, "invalid_request", "A photo is damaged.")
        folder.mkdirs()
        File.createTempFile("photo", ".jpg", folder).apply { writeBytes(jpeg) }.absolutePath
    }

    /**
     * The Wi-Fi sharing began on. A network gets a new number each time it reconnects, so it is known by the
     * phone's address together with its router and name servers. Another network must never be served.
     */
    private data class HomeWifi(val address: Inet4Address, val surroundings: Set<String>)

    private fun wifiAddress(): HomeWifi? {
        val manager = getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return manager.allNetworks.firstNotNullOfOrNull { network ->
            val caps = manager.getNetworkCapabilities(network)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return@firstNotNullOfOrNull null
            val link = manager.getLinkProperties(network) ?: return@firstNotNullOfOrNull null
            val ip = link.linkAddresses.map { it.address }.filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isAnyLocalAddress }
            ip?.let { address ->
                val routers = link.routes.mapNotNull { it.gateway }.filterIsInstance<Inet4Address>().filterNot { it.isAnyLocalAddress }
                val names = link.dnsServers.filterIsInstance<Inet4Address>()
                HomeWifi(address, (routers + names).mapNotNullTo(mutableSetOf()) { it.hostAddress } + listOfNotNull(link.domains))
            }
        }
    }

    private fun notification(tag: String, clock: ServerClock? = null): Notification {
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
            .setSmallIcon(R.drawable.ic_stat_tinymodels)
            .setContentTitle(title)
            .setContentText(getString(R.string.server_notification_active))
            .setContentIntent(open)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, getString(R.string.server_stop), stop)
            .apply {
                if (clock == null) return@apply
                // Counts down to the end, or up when there is none.
                val now = SystemClock.elapsedRealtime()
                val left = clock.left(now)
                setUsesChronometer(true)
                setChronometerCountDown(left != null)
                setWhen(System.currentTimeMillis() + (left ?: -clock.ranFor(now)))
            }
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
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) stopBecause(ServerFailure.LOW_MEMORY)
    }

    override fun onDestroy() {
        getSystemService(PowerManager::class.java).removeThermalStatusListener(thermalListener)
        letSleep()
        closeTransports()
        scope.cancel()
        if (task == null) AppServerController.ended(runningTag)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private class Rejected(val reason: ServerFailure) : Exception()

    private companion object {
        const val STARTUP_TIMEOUT_MS = 120_000L
        const val WIFI_BREAK_MS = 2 * 60_000L
        const val CHANNEL_ID = "app_server"
        const val NOTIFICATION_ID = 48021
    }
}
