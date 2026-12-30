package com.ai.tinymodels.feature.imagegen

import android.content.Context
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.ImageGenerationEngine
import com.ai.tinymodels.core.imagegen.ImageGenerationError
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.core.imagegen.ImageRuntimeReservation
import com.ai.tinymodels.core.imagegen.LocalImageSafety
import com.ai.tinymodels.core.imagegen.SdCppImageBackend
import com.ai.tinymodels.core.imagegen.requirePublishableOutput
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class StudioThermalLimit : Exception()

/** Makes one picture and frees the engine again. Shared by Image Studio and the App Server, so both check the same things. */
internal class PictureMaker(
    private val context: Context,
    private val models: ImageModelRepository,
    private val reservation: ImageRuntimeReservation,
    private val deviceRamMb: Int
) {
    interface Watcher {
        fun engine(engine: ImageGenerationEngine) = Unit
        fun loaded() = Unit
        fun step(step: Int, total: Int?) = Unit
        fun generated() = Unit
        fun checking() = Unit
    }

    /** A PNG in the cache; the caller deletes it. With [check] it has passed the safety model. */
    suspend fun make(modelId: String, request: ImageGenerationRequest, check: Boolean, watcher: Watcher): File {
        val temp = File(context.cacheDir, "imagegen-tmp")
        var output: File? = null
        try {
            models.withInstalledModel(modelId) { manifest, directory ->
                // The queued request can go stale. Check the resolved, verified model.
                when (ImageModelFitPolicy.evaluate(manifest, context.imageDeviceSnapshot(), installed = true)) {
                    ImageModelFit.INSUFFICIENT_RAM, ImageModelFit.LOW_HEADROOM -> throw ImageGenerationError.LowRam()
                    ImageModelFit.INSUFFICIENT_STORAGE -> throw ImageGenerationError.LowStorage()
                    ImageModelFit.BACKEND_UNAVAILABLE -> throw ImageGenerationError.BackendUnavailable()
                    ImageModelFit.TOO_HOT -> throw StudioThermalLimit()
                    ImageModelFit.READY -> Unit
                }
                val memory = MemoryUtils.snapshot(context)
                if (!studioHeadroom(memory.availableBytes, memory.thresholdBytes, memory.lowMemory,
                        manifest.files.sumOf { it.sizeBytes })) throw ImageGenerationError.LowRam()
                // Only this lease writes here. Reclaim leftovers after abrupt process death.
                temp.listFiles()?.filter { it.name.startsWith("render-") && it.extension == "png" }?.forEach { it.delete() }
                val engine = ImageGenerationEngine(SdCppImageBackend(), reservation, temp, deviceRamMb)
                watcher.engine(engine)
                try {
                    currentCoroutineContext().ensureActive()
                    engine.load(manifest, directory)
                    currentCoroutineContext().ensureActive()
                    watcher.loaded()
                    engine.generate(request).collect { progress ->
                        if (progress.outputPng != null) output = progress.outputPng
                        else watcher.step(progress.step, progress.totalSteps)
                    }
                    watcher.generated()
                } finally {
                    withContext(NonCancellable) { engine.close() }
                }
            }
            // Close diffusion before running the safety model so the native engines don't
            // compete for memory. No preview, DB write or public copy can precede this check.
            if (check) {
                watcher.checking()
                requirePublishableOutput { LocalImageSafety.classify(context, checkNotNull(output)) }
            }
            return checkNotNull(output).also { output = null }
        } finally {
            output?.delete()
        }
    }
}
