package com.ai.tinymodels.core.imagegen

import androidx.annotation.Keep
import java.io.File

@Keep
internal fun interface SdProgress {
    fun step(completed: Int, total: Int)
}

internal interface SdBridge {
    fun isAvailable(): Boolean
    fun load(paths: Map<ImageFileRole, String>, threads: Int, out: LongArray): Int
    fun loadVulkan(paths: Map<ImageFileRole, String>, threads: Int, out: LongArray): Int = 7
    fun generate(
        handle: Long, run: Long, request: ImageGenerationRequest,
        output: File, progress: SdProgress,
    ): Int
    fun cancel(handle: Long, run: Long)
    fun close(handle: Long)
}

/** The only entry points into libtinysd. Keep names stable for JNI and the step callback. */
@Keep
internal object StableDiffusionBridge : SdBridge {
    private val available by lazy {
        try {
            System.loadLibrary("tinysd")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    override fun isAvailable(): Boolean = available

    internal fun vulkanRegisteredForTest(): Boolean = available && nativeVulkanRegistered()

    override fun load(paths: Map<ImageFileRole, String>, threads: Int, out: LongArray) =
        nativeLoad(
            out, paths.getValue(ImageFileRole.CHECKPOINT), paths[ImageFileRole.VAE],
            paths[ImageFileRole.TAE], paths[ImageFileRole.CLIP], threads, false,
        )

    override fun loadVulkan(paths: Map<ImageFileRole, String>, threads: Int, out: LongArray) =
        nativeLoad(out, paths.getValue(ImageFileRole.CHECKPOINT), paths[ImageFileRole.VAE],
            paths[ImageFileRole.TAE], paths[ImageFileRole.CLIP], threads, true)

    override fun generate(
        handle: Long, run: Long, request: ImageGenerationRequest,
        output: File, progress: SdProgress,
    ): Int = with(request) {
        // JNI's modified UTF-8 cannot round-trip supplementary letters or emoji.
        nativeGenerate(
            handle, run, output.absolutePath, prompt.encodeToByteArray(), negativePrompt.encodeToByteArray(),
            width, height, steps, guidanceScale, seed, sampler, scheduler, clipSkip, tiledDecode,
            startImage?.pixels, startImage?.strength ?: 0f, progress,
        )
    }

    override fun cancel(handle: Long, run: Long) = nativeCancel(handle, run)
    override fun close(handle: Long) = nativeClose(handle)

    private external fun nativeVulkanRegistered(): Boolean

    private external fun nativeLoad(
        handleOut: LongArray, checkpoint: String, vae: String?, tae: String?, clip: String?, threads: Int, vulkan: Boolean,
    ): Int

    private external fun nativeGenerate(
        handle: Long, run: Long, path: String, prompt: ByteArray, negative: ByteArray,
        width: Int, height: Int, steps: Int, guidance: Float, seed: Long, sampler: String,
        scheduler: String, clipSkip: Int, tiled: Boolean, start: ByteArray?, strength: Float, progress: SdProgress,
    ): Int

    private external fun nativeCancel(handle: Long, run: Long)
    private external fun nativeClose(handle: Long)
}
