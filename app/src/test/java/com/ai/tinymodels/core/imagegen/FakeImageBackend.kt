package com.ai.tinymodels.core.imagegen

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import java.io.File
import java.util.Base64

internal class FakeImageBackend : ImageGenerationBackend {
    override val type = ImageBackendType.FAKE
    var calls = 0
    var loads = 0
    var cancels = 0
    var cancelHook: () -> Unit = {}
    var closes = 0
    val started = CompletableDeferred<Unit>()
    var lastRequest: ImageGenerationRequest? = null
    var generateHook: suspend () -> Unit = {}
    var overridePng: ByteArray? = null
    var loadHook: suspend () -> Unit = {}
    var closeHook: suspend () -> Unit = {}

    override suspend fun load(manifest: ImageModelManifest, modelDir: File) {
        loads++
        loadHook()
    }

    override fun generate(request: ImageGenerationRequest, outputPng: File) = flow {
        calls++
        lastRequest = request
        outputPng.writeText("partial")
        started.complete(Unit)
        emit(ImageGenerationProgress(1, request.steps, 10))
        generateHook()
        outputPng.writeBytes(overridePng ?: Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
        ))
        emit(ImageGenerationProgress(request.steps, request.steps, 200))
    }

    override fun cancel() {
        cancels++
        cancelHook()
    }

    override suspend fun close() {
        closes++
        closeHook()
    }
}
