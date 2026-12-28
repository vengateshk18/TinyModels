package com.ai.tinymodels.feature.imagegen

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ai.tinymodels.R
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.core.imagegen.ImageAccelerationPolicy
import com.ai.tinymodels.core.imagegen.ImageBackendType
import com.ai.tinymodels.core.imagegen.ImageGpuRecovery
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.ImageGenerationEngine
import com.ai.tinymodels.core.imagegen.ImageGenerationError
import com.ai.tinymodels.core.imagegen.ImageRuntimeReservation
import com.ai.tinymodels.core.imagegen.ImageSafetyWeights
import com.ai.tinymodels.core.imagegen.LocalImageSafety
import com.ai.tinymodels.core.imagegen.requirePublishableOutput
import com.ai.tinymodels.core.imagegen.SdCppImageBackend
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.imagegen.ImageBenchmarkResult
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.data.imagegen.ImageModelTransferException
import com.ai.tinymodels.data.imagegen.ImageModelTransferIssue
import com.ai.tinymodels.feature.startup.appEntryIntent
import com.ai.tinymodels.feature.server.isAppServerSharing
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** One visible user request, never sticky. The only parcelled value is an opaque one-use ticket. */
@AndroidEntryPoint
class ImageGenerationService : Service() {
    @Inject lateinit var models: ImageModelRepository
    @Inject lateinit var images: GeneratedImageRepository
    @Inject lateinit var reservation: ImageRuntimeReservation
    @Inject lateinit var preferences: SettingsRepository
    @Inject internal lateinit var gpuRecovery: ImageGpuRecovery

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sessions = imageStudioSessions
    private var active: String? = null
    private var lastStart = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val id = intent?.data?.lastPathSegment
        if (intent?.action == CANCEL) {
            if (id != null && active == id) sessions.cancel(id)
            if (active == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (active != null) return START_NOT_STICKY
        val run = id?.let { sessions.claim(it) }
        if (id == null || run == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (isAppServerSharing()) {
            sessions.finish(id, StudioState.Failed(StudioError.SERVER_SHARING))
            stopSelf(startId)
            return START_NOT_STICKY
        }
        active = id
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(id, run.benchmark),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        } catch (_: RuntimeException) {
            complete(id, StudioState.Failed(StudioError.START))
            return START_NOT_STICKY
        }
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) { render(id, run) }
            } catch (_: TimeoutCancellationException) {
                StudioState.Failed(StudioError.FAILED)
            } catch (_: CancellationException) {
                StudioState.Cancelled
            } catch (_: ImageGenerationError.Cancelled) {
                StudioState.Cancelled
            } catch (_: OutOfMemoryError) {
                StudioState.Failed(StudioError.LOW_RAM)
            } catch (_: LinkageError) {
                StudioState.Failed(StudioError.BACKEND)
            } catch (error: Exception) {
                // Never log vendor errors: native exceptions may include private paths and prompts.
                StudioState.Failed(error.studioError())
            }
            complete(id, result)
        }
        return START_NOT_STICKY
    }

    private suspend fun render(id: String, run: RenderJob): StudioState {
        if (!ImageSafetyWeights.isVerified(this)) return StudioState.Failed(StudioError.SAFETY_UNAVAILABLE)
        val power = getSystemService(PowerManager::class.java)
        if (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            return StudioState.Failed(StudioError.HOT)
        }
        val wake = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TinyModels:ImageStudio")
            .apply { setReferenceCounted(false) }
        val limit = studioTimeLimitMs(run.request)
        val temp = File(cacheDir, "imagegen-tmp")
        val saved = mutableListOf<String>()
        val started = SystemClock.elapsedRealtime()
        val peak = AtomicLong()
        var loaded = 0L
        var generated = 0L
        var output: File? = null
        // A stale marker means a previous process died during native GPU work.
        // Persist CPU before removing it; if DataStore is unavailable, fail closed.
        if (gpuRecovery.hasAbandonedAttempt()) {
            try {
                gpuRecovery.recoverAfterCrash { preferences.setImagePreferVulkan(false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The marker and current-process quarantine still prevent GPU use.
            }
        }
        val userPrefersGpu = if (!BuildConfig.IMAGE_STUDIO_VULKAN) false else try {
            preferences.getSettings().imagePreferVulkan
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        val allowGpu = ImageAccelerationPolicy.attemptGpu(
            BuildConfig.IMAGE_STUDIO_VULKAN,
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x00402000),
            userPrefersGpu, run.benchmark,
        )
        val gpuLimit = ImageAccelerationPolicy.gpuDeadlineMs(limit)
        try {
            repeat(run.count) { index ->
                val request = run.request.copy(seed = (run.request.seed + index) % (Int.MAX_VALUE.toLong() + 1))
                // Held until the run ends and renewed by every step, so a phone with its screen off never sleeps in between.
                wake.acquire(limit + 60_000)
                // Stop always belongs to the whole picture, not a nested GPU deadline.
                onePicture { pictureJob ->
                    sessions.onCancel(id) { pictureJob.cancel() }
                    currentCoroutineContext().ensureActive()
                    models.withInstalledModel(run.modelId) { manifest, directory ->
                        val weights = manifest.files.sumOf { it.sizeBytes }
                        fun checkCpuFit() {
                            when (ImageModelFitPolicy.evaluate(manifest, imageDeviceSnapshot(), installed = true)) {
                                ImageModelFit.INSUFFICIENT_RAM, ImageModelFit.LOW_HEADROOM -> throw ImageGenerationError.LowRam()
                                ImageModelFit.INSUFFICIENT_STORAGE -> throw ImageGenerationError.LowStorage()
                                ImageModelFit.BACKEND_UNAVAILABLE -> throw ImageGenerationError.BackendUnavailable()
                                ImageModelFit.TOO_HOT -> throw StudioThermalLimit()
                                ImageModelFit.READY -> Unit
                            }
                            val memory = MemoryUtils.snapshot(this@ImageGenerationService)
                            if (!studioHeadroom(memory.availableBytes, memory.thresholdBytes, memory.lowMemory, weights))
                                throw ImageGenerationError.LowRam()
                        }
                        checkCpuFit()
                        temp.listFiles()?.filter { it.name.startsWith("render-") && it.extension == "png" }
                            ?.forEach { it.delete() }
                        val sample = if (run.benchmark) CoroutineScope(currentCoroutineContext()).launch {
                            while (isActive) {
                                peak.updateAndGet { maxOf(it, sampleRssMb()) }
                                delay(250)
                            }
                        } else null
                        try {
                            val memory = MemoryUtils.snapshot(this@ImageGenerationService)
                            var gpu = allowGpu && !gpuRecovery.isQuarantined() &&
                                ImageModelFitPolicy.hasGpuHeadroom(memory.availableBytes, memory.thresholdBytes, memory.lowMemory, weights)
                            // At most one GPU attempt, then a separately timed CPU attempt.
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                checkCpuFit()
                                if (gpu && !gpuRecovery.begin()) gpu = false
                                val thisGpu = gpu
                                val budget = if (thisGpu) gpuLimit else limit
                                val backend = SdCppImageBackend(preferVulkan = thisGpu, allowLoadFallback = false)
                                val engine = ImageGenerationEngine(backend, reservation, temp, run.deviceRamMb)
                                sessions.onCancel(id) { pictureJob.cancel(); engine.cancel() }
                                var retry = false
                                var closeCompleted = false
                                try {
                                    wake.acquire(budget + 60_000)
                                    suspend fun performAttempt() {
                                        engine.load(manifest, directory)
                                        currentCoroutineContext().ensureActive()
                                        sessions.processor(id, backend.type)
                                        loaded = SystemClock.elapsedRealtime()
                                        sessions.progress(id, 0)
                                        engine.generate(request).collect { progress ->
                                            if (progress.outputPng != null) output = progress.outputPng
                                            else sessions.progress(id, progress.step, progress.totalSteps)
                                        }
                                        generated = SystemClock.elapsedRealtime()
                                    }
                                    if (thisGpu) {
                                        // withTimeoutOrNull catches only this attempt's timeout, not Stop.
                                        retry = withTimeoutOrNull(budget) { performAttempt(); true } != true
                                    } else withTimeout(budget) { performAttempt() }
                                } catch (error: ImageGenerationError) {
                                    currentCoroutineContext().ensureActive()
                                    // Strict GPU load errors can occur before backend.type is set.
                                    retry = thisGpu && output == null &&
                                        ImageAccelerationPolicy.mayRetryOnCpu(ImageBackendType.SDCPP_VULKAN, error)
                                    if (!retry) throw error
                                } finally {
                                    try {
                                        // No second backend can start while the first owns native resources.
                                        withContext(NonCancellable) { engine.close() }
                                        closeCompleted = true
                                    } finally {
                                        if (thisGpu) {
                                            if (closeCompleted) gpuRecovery.finish(quarantine = retry)
                                            else gpuRecovery.closeDidNotComplete()
                                        }
                                    }
                                }
                                if (!retry) break
                                // Do not publish a result that raced the deadline; old native work is closed.
                                output?.delete()
                                output = null
                                gpu = false
                                sessions.processor(id, null)
                                currentCoroutineContext().ensureActive()
                                // CPU gets its entire deadline and fresh storage/RAM/thermal admission.
                            }
                        } finally {
                            sample?.cancel()
                        }
                    }
                    // Safety is outside both inference budgets and runs only after native close.
                    if (!run.benchmark) {
                        sessions.onCancel(id) { pictureJob.cancel() }
                        sessions.checking(id)
                        wake.acquire(180_000L)
                        withTimeout(120_000L) {
                            requirePublishableOutput { LocalImageSafety.classify(this@ImageGenerationService, checkNotNull(output)) }
                        }
                    }
                }
                val elapsed = SystemClock.elapsedRealtime() - started
                val png = checkNotNull(output)
                currentCoroutineContext().ensureActive()
                if (!sessions.beginSave(id)) return done(saved, started, power) ?: StudioState.Cancelled
                val imageId = withContext(NonCancellable) {
                    if (run.benchmark) {
                        val load = loaded - started
                        val peakMb = peak.get().takeIf { it > 0L } ?: error("Unmeasurable RSS")
                        images.saveBenchmark(ImageBenchmarkResult(
                            modelId = run.modelId, loadMs = load, stepMs = (generated - loaded) / run.request.steps,
                            totalMs = elapsed, peakRamMb = peakMb,
                        ))
                        null
                    } else images.save(run.modelId, request, png).id
                }
                output = null
                if (imageId == null) return done(saved, started, power, benchmark = true)!!
                saved += imageId
                if (index + 1 < run.count && !sessions.nextImage(id)) return done(saved, started, power)!!
            }
            return done(saved, started, power)!!
        } catch (failure: Exception) {
            // Stopped, blocked or out of memory partway: the pictures already saved still count.
            return done(saved, started, power) ?: throw failure
        } finally {
            output?.delete()
            if (wake.isHeld) wake.release()
        }
    }

    private fun done(saved: List<String>, started: Long, power: PowerManager, benchmark: Boolean = false): StudioState.Done? {
        if (saved.isEmpty() && !benchmark) return null
        val battery = runCatching {
            getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrNull()?.takeIf { it in 0..100 }
        return StudioState.Done(saved.firstOrNull(), SystemClock.elapsedRealtime() - started, battery,
            runCatching { power.currentThermalStatus }.getOrNull(), saved.toList())
    }

    private fun complete(id: String, result: StudioState) {
        if (active == id) {
            active = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(lastStart)
        }
        sessions.finish(id, result)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        active?.let(sessions::cancel)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        active?.let(sessions::cancel)
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun notification(id: String, benchmark: Boolean): Notification {
        val title = getString(if (benchmark) R.string.image_entry_benchmark else R.string.image_studio_title)
        val channel = NotificationChannel(CHANNEL, getString(R.string.image_studio_title), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        // A unique data URI, not just extras, keeps stale Cancel actions scoped to their own run.
        val cancel = PendingIntent.getService(this, 0, Intent(this, ImageGenerationService::class.java)
            .setData(ticket(id)).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, NOTIFICATION_ID, appEntryIntent(this)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tinymodels)
            .setContentTitle(title)
            .setContentText(getString(R.string.image_studio_running))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(0, 0, true)
            .addAction(0, getString(R.string.common_cancel), cancel)
            .build()
    }

    internal companion object {
        private const val CHANNEL = "image_generation"
        private const val NOTIFICATION_ID = 48024
        private const val CANCEL = "com.ai.tinymodels.CANCEL_IMAGE"
        fun ticket(id: String): Uri = Uri.parse("tinymodels://render/$id")
    }
}

// Sample the full app's current resident set, not a historical high-water mark or just the JVM heap.
private fun sampleRssMb(): Long = runCatching {
    File("/proc/self/status").useLines { lines ->
        lines.first { it.startsWith("VmRSS:") }.substringAfter(':').trim().substringBefore(' ').toLong() / 1024
    }
}.getOrDefault(0L)

private class StudioThermalLimit : Exception()

internal fun Exception.studioError(): StudioError = when (this) {
    is StudioThermalLimit -> StudioError.HOT
    is ImageGenerationError.LowRam -> StudioError.LOW_RAM
    is ImageGenerationError.LowStorage -> StudioError.STORAGE
    is ImageGenerationError.InvalidModel -> StudioError.MODEL
    is ImageGenerationError.BackendUnavailable -> StudioError.BACKEND
    is ImageGenerationError.OutputBlocked -> StudioError.OUTPUT_BLOCKED
    is ImageGenerationError.SafetyUnavailable -> StudioError.SAFETY_UNAVAILABLE
    is ImageGenerationError.NativeFailed -> when {
        code != ImageGenerationError.BUSY -> StudioError.FAILED
        isAppServerSharing() -> StudioError.SERVER_SHARING
        else -> StudioError.BUSY
    }
    is ImageGenerationError.AdjustmentRequired, is ImageGenerationError.Rejected -> StudioError.INVALID
    is ImageModelTransferException -> when (reason) {
        ImageModelTransferIssue.INVALID_FILE -> StudioError.FILE
        ImageModelTransferIssue.LOW_STORAGE -> StudioError.STORAGE
        ImageModelTransferIssue.LOW_RAM -> StudioError.LOW_RAM
        ImageModelTransferIssue.LICENSE_REQUIRED -> StudioError.MODEL
        ImageModelTransferIssue.BUSY -> StudioError.BUSY
        ImageModelTransferIssue.UNAVAILABLE -> StudioError.MODEL
        ImageModelTransferIssue.IO -> StudioError.FILE
    }
    else -> StudioError.FAILED
}

