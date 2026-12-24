package com.ai.tinymodels.core.imagegen

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

class ImageGenerationEngine(
    private val backend: ImageGenerationBackend,
    private val reservation: ImageRuntimeReservation,
    private val outputDir: File,
    private val deviceRamMb: Int,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val availableBytes: () -> Long = { outputDir.usableSpace },
) {
    private val gate = Mutex()
    private val owner = Any()
    private var reserved = false
    private var loaded: ImageModelManifest? = null

    // Cancellation cannot take gate: a native step can be blocking while generation owns it.
    private val signals = Any()
    private var active: Generation? = null
    private var closing = false
    private var cancellationEpoch = 0L

    private class Generation {
        lateinit var worker: Job
        var cancelled = false
    }

    suspend fun load(manifest: ImageModelManifest, dir: File) = exclusive {
        if (reserved) busy()
        val startEpoch = synchronized(signals) { cancellationEpoch }
        val snapshot = manifest.copy(
            files = manifest.files.toList(),
            highResolutionRamMb = manifest.highResolutionRamMb.toMap(),
        )
        try {
            withContext(dispatcher) {
                if (snapshot.validate().isFailure) throw ImageGenerationError.InvalidModel()
                if (deviceRamMb < snapshot.minRamMb) throw ImageGenerationError.LowRam()
                outputDir.mkdirs()
                checkStorage()
                // A checksum can read hundreds of MB. Respect both job and explicit cancellation.
                val context = currentCoroutineContext()
                val checkCancelled = {
                    context.ensureActive()
                    synchronized(signals) {
                        if (closing || startEpoch != cancellationEpoch) throw ImageGenerationError.Cancelled()
                    }
                }
                if (snapshot.verifyFiles(dir, checkCancelled).isFailure) throw ImageGenerationError.InvalidModel()
                checkCancelled()
                if (!reservation.tryAcquire(owner)) busy()
                reserved = true
                checkCancelled()
                backend.load(snapshot, dir)
                checkCancelled()
                loaded = snapshot
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable + dispatcher) { unload() }
            throw failure
        }
    }

    fun generate(request: ImageGenerationRequest): Flow<ImageGenerationProgress> = channelFlow {
        val run = Generation()
        val collector = currentCoroutineContext()
        // Keep the collector responsive to cancellation even inside a blocking native call.
        val worker = launch(dispatcher) {
            exclusive {
                val manifest = loaded ?: throw ImageGenerationError.BackendUnavailable()
                when (val policy = clampRequest(request, manifest, deviceRamMb)) {
                    is ClampResult.Blocked -> if (policy.reason == RequestIssue.LOW_RAM) {
                        throw ImageGenerationError.LowRam()
                    } else {
                        throw ImageGenerationError.Rejected(policy.reason)
                    }
                    is ClampResult.Ready -> if (policy.notes.isNotEmpty()) {
                        throw ImageGenerationError.AdjustmentRequired(policy)
                    }
                }
                checkStorage()
                run.worker = currentCoroutineContext().job
                synchronized(signals) {
                    if (closing) busy()
                    active = run
                }
                try {
                    generatePng(request) { send(it) }
                } catch (failure: Throwable) {
                    synchronized(signals) {
                        if (run.cancelled) {
                            // A cancelled collector must not fail its parent with a domain error.
                            collector.ensureActive()
                            throw ImageGenerationError.Cancelled()
                        }
                        if (failure is CancellationException) signal(run)
                    }
                    throw failure
                } finally {
                    synchronized(signals) { active = null }
                }
            }
        }
        try {
            worker.join()
        } finally {
            synchronized(signals) { if (active === run) signal(run) }
        }
    }.buffer(Channel.RENDEZVOUS)

    private suspend fun generatePng(
        request: ImageGenerationRequest,
        publish: suspend (ImageGenerationProgress) -> Unit,
    ) {
        val output = File.createTempFile("render-", ".png", outputDir)
        var delivered = false
        try {
            currentCoroutineContext().ensureActive()
            val start = System.nanoTime()
            var last: ImageGenerationProgress? = null
            backend.generate(request, output).collect { step ->
                currentCoroutineContext().ensureActive()
                last = step
                if (step.step != step.totalSteps) publish(step.copy(outputPng = null))
            }
            currentCoroutineContext().ensureActive()
            if (!output.hasPngHeader()) {
                throw ImageGenerationError.NativeFailed(ImageGenerationError.FAILED)
            }
            val elapsed = last?.elapsedMs ?: ((System.nanoTime() - start) / 1_000_000)
            publish(ImageGenerationProgress(request.steps, request.steps, elapsed, output))
            delivered = true
        } finally {
            if (!delivered) Files.deleteIfExists(output.toPath())
        }
    }

    fun cancel() {
        synchronized(signals) {
            cancellationEpoch++
            active?.let(::signal)
        }
    }

    /** Called under signals so a late callback can never cancel the next run. */
    private fun signal(run: Generation) {
        if (run.cancelled) return
        run.cancelled = true
        try {
            backend.cancel()
        } catch (_: UnsatisfiedLinkError) {
            // A missing native signal must not bypass joining and closing the engine.
        } catch (_: Exception) {
            // Backend cancellation is best-effort; structured cancellation still drains it.
        } finally {
            run.worker.cancel()
        }
    }

    suspend fun close() {
        synchronized(signals) {
            closing = true
            active?.let(::signal)
        }
        withContext(NonCancellable + dispatcher) {
            gate.withLock { unload() }
        }
    }

    /** Keep the reservation if native close fails. A subsequent close can retry. */
    private suspend fun unload() {
        loaded = null
        if (!reserved) return
        backend.close()
        reservation.release(owner)
        reserved = false
    }

    private fun checkStorage() {
        if (!Files.isDirectory(outputDir.toPath(), NOFOLLOW_LINKS) || availableBytes() < IMAGE_GENERATION_WORKSPACE_BYTES) {
            throw ImageGenerationError.LowStorage()
        }
    }

    private suspend inline fun exclusive(block: () -> Unit) {
        if (!gate.tryLock()) busy()
        try {
            synchronized(signals) { if (closing) busy() }
            block()
        } catch (link: UnsatisfiedLinkError) {
            throw ImageGenerationError.BackendUnavailable()
        } catch (oom: OutOfMemoryError) {
            throw ImageGenerationError.LowRam()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ImageGenerationError) {
            throw error
        } catch (failure: Exception) {
            throw ImageGenerationError.NativeFailed(ImageGenerationError.FAILED)
        } finally {
            gate.unlock()
        }
    }

    private fun busy(): Nothing = throw ImageGenerationError.NativeFailed(ImageGenerationError.BUSY)
}

/** Only a cheap format sanity check. The publication path still decodes and classifies pixels. */
private fun File.hasPngHeader(): Boolean {
    val signature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82)
    if (!Files.isRegularFile(toPath(), NOFOLLOW_LINKS) || length() < signature.size) return false
    return DataInputStream(inputStream()).use {
        val header = ByteArray(signature.size)
        it.readFully(header)
        header.contentEquals(signature)
    }
}
