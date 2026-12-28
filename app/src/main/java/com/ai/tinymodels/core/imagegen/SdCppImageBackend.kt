package com.ai.tinymodels.core.imagegen

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import kotlin.coroutines.resume

/** The owning ImageGenerationEngine verifies digests and reserves the process runtime. */
class SdCppImageBackend internal constructor(
    private val bridge: SdBridge,
    private val preferVulkan: Boolean = false,
    private val allowLoadFallback: Boolean = true,
) : ImageGenerationBackend {
    constructor(preferVulkan: Boolean = false, allowLoadFallback: Boolean = true) : this(StableDiffusionBridge, preferVulkan, allowLoadFallback)

    @Volatile private var loadedType = ImageBackendType.SDCPP_CPU
    override val type: ImageBackendType get() = loadedType
    private val lifecycle = Mutex()
    private var handle = 0L
    private var model: ImageModelManifest? = null

    // Cancellation cannot acquire lifecycle: the generating thread owns it until the last write.
    private val signals = Any()
    private var sequence = 0L
    private var running = 0L
    private var cancelled = false

    override suspend fun load(manifest: ImageModelManifest, modelDir: File) = withContext(Dispatchers.Default) {
        lifecycle.withLock {
            if (handle != 0L) throw ImageGenerationError.NativeFailed(ImageGenerationError.BUSY)
            if (!bridge.isAvailable()) throw ImageGenerationError.BackendUnavailable()
            if (manifest.validate().isFailure) throw ImageGenerationError.InvalidModel()
            val paths = manifest.files.associate { it.role to File(modelDir, it.name).absolutePath }
            val out = LongArray(1)
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
            loadedType = ImageBackendType.SDCPP_CPU
            if (preferVulkan) {
                val code = bridge.loadVulkan(paths, threads, out)
                if (code == 0 && out[0] != 0L) {
                    loadedType = ImageBackendType.SDCPP_VULKAN
                } else {
                    // A failed constructor must never leak a partial GPU handle.
                    if (out[0] != 0L) bridge.close(out[0])
                    out[0] = 0L
                    if (!allowLoadFallback) {
                        if (code == 0) throw ImageGenerationError.BackendUnavailable()
                        checkStatus(code)
                    }
                    if (code !in setOf(0, 2, 3, 6, 7)) checkStatus(code)
                    currentCoroutineContext().ensureActive()
                }
            }
            if (loadedType == ImageBackendType.SDCPP_CPU) checkStatus(bridge.load(paths, threads, out))
            if (out[0] == 0L) throw ImageGenerationError.InvalidModel()
            handle = out[0]
            model = manifest
        }
    }

    override fun generate(request: ImageGenerationRequest, outputPng: File): Flow<ImageGenerationProgress> =
        channelFlow {
            withContext(Dispatchers.Default) {
                lifecycle.withLock {
                    val manifest = model ?: throw ImageGenerationError.BackendUnavailable()
                    val policy = clampRequest(request, manifest, Int.MAX_VALUE)
                    if (policy is ClampResult.Blocked) throw ImageGenerationError.Rejected(policy.reason)
                    if (policy is ClampResult.Ready && policy.request != request) {
                        throw ImageGenerationError.AdjustmentRequired(policy)
                    }
                    // Never truncate a previously saved image or follow a symlink.
                    if (!Files.isRegularFile(outputPng.toPath(), NOFOLLOW_LINKS) || outputPng.length() != 0L) {
                        throw ImageGenerationError.NativeFailed(ImageGenerationError.FAILED)
                    }
                    val start = System.nanoTime()
                    fun elapsed() = (System.nanoTime() - start) / 1_000_000
                    val run = synchronized(signals) {
                        cancelled = false
                        running = ++sequence
                        running
                    }
                    var success = false
                    try {
                        // Run synchronously, not on a detached job. Cancellation signals JNI but
                        // never frees the context, closes the flow or deletes a file mid-write.
                        val status = suspendCancellableCoroutine<Int> { cont ->
                            cont.invokeOnCancellation { cancelRun(run) }
                            if (cont.isActive) {
                                cont.resume(bridge.generate(handle, run, request, outputPng) { step, total ->
                                    // Sampling completion is followed by VAE decode + PNG encoding.
                                    // A start picture replaces the first steps, so fewer run.
                                    if ((total == request.steps || request.startImage != null) && step in 0 until total) {
                                        trySend(ImageGenerationProgress(step, total, elapsed()))
                                    }
                                })
                            }
                        }
                        currentCoroutineContext().ensureActive()
                        synchronized(signals) {
                            if (cancelled) throw ImageGenerationError.Cancelled()
                            running = 0L
                        }
                        checkStatus(status)
                        send(ImageGenerationProgress(request.steps, request.steps, elapsed()))
                        success = true
                    } finally {
                        synchronized(signals) { running = 0L }
                        if (!success) Files.deleteIfExists(outputPng.toPath())
                    }
                }
            }
        }.buffer(101) // Up to 100 sampler steps and one completion, never block a native callback.

    override fun cancel() = cancelRun(null)

    private fun cancelRun(target: Long?) {
        synchronized(signals) {
            if (running == 0L || cancelled || (target != null && target != running)) return
            cancelled = true
            bridge.cancel(handle, running)
        }
    }

    override suspend fun close() {
        cancel()
        withContext(NonCancellable + Dispatchers.Default) {
            lifecycle.withLock {
                if (handle != 0L) bridge.close(handle)
                handle = 0L
                model = null
            }
        }
    }

    // Our stable JNI status values, not upstream sd_status_t (which can change between pins).
    private fun checkStatus(status: Int) {
        when (status) {
            0 -> Unit
            1 -> throw ImageGenerationError.Rejected(RequestIssue.INVALID_REQUEST)
            2 -> throw ImageGenerationError.InvalidModel()
            3 -> throw ImageGenerationError.LowRam()
            4 -> throw ImageGenerationError.Cancelled()
            5 -> throw ImageGenerationError.LowStorage()
            7 -> throw ImageGenerationError.BackendUnavailable()
            else -> throw ImageGenerationError.NativeFailed(status)
        }
    }
}
