package com.ai.tinymodels.feature.server

import android.content.Context
import android.os.PowerManager
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.ImageGenerationError
import com.ai.tinymodels.core.imagegen.ImageRuntimeReservation
import com.ai.tinymodels.core.imagegen.ImageSafetyWeights
import com.ai.tinymodels.core.inference.embedding.EmbedderHost
import com.ai.tinymodels.core.voice.NaturalVoiceHost
import com.ai.tinymodels.core.voice.VoiceEngine
import com.ai.tinymodels.core.voice.writeWav
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnStore
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.data.imagegen.ImageModelTransferException
import com.ai.tinymodels.feature.imagegen.PictureMaker
import com.ai.tinymodels.feature.imagegen.StudioQuality
import com.ai.tinymodels.feature.imagegen.StudioStyle
import com.ai.tinymodels.feature.imagegen.StudioThermalLimit
import com.ai.tinymodels.feature.imagegen.explicitRequest
import com.ai.tinymodels.feature.imagegen.onePicture
import com.ai.tinymodels.feature.imagegen.studioRequest
import com.ai.tinymodels.feature.imagegen.studioTimeLimitMs
import com.ai.tinymodels.feature.server.api.ApiError
import com.ai.tinymodels.feature.server.api.EmbeddingCall
import com.ai.tinymodels.feature.server.api.ExtraModel
import com.ai.tinymodels.feature.server.api.PictureCall
import com.ai.tinymodels.feature.server.api.ServerExtras
import com.ai.tinymodels.feature.server.api.SpeechCall
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** A name every client can put in JSON and in an address. */
internal fun apiModelId(id: String): String = id.replace(Regex("[^A-Za-z0-9._-]"), "-")

/** Pictures, voices and document search for clients, made by the same engines as in the app. Nothing is saved. */
internal class AppServerExtras @Inject constructor(
    @ApplicationContext private val context: Context,
    private val imageModels: ImageModelRepository,
    private val reservation: ImageRuntimeReservation,
    private val voices: NaturalVoiceHost,
    private val embedder: EmbedderHost,
    private val addOns: AddOnStore
) {
    fun of(route: ServerRoute): ServerExtras = object : ServerExtras {
        override suspend fun models() = withContext(Dispatchers.IO) {
            pictures().map { ExtraModel(apiModelId(it.manifest.id), "image") } +
                listOfNotNull(
                    ExtraModel(ServerExtras.VOICES, "speech").takeIf { addOns.installed(AddOn.NATURAL_VOICES) },
                    ExtraModel(ServerExtras.SEARCH, "embedding").takeIf { addOns.installed(AddOn.DOCUMENT_SEARCH) }
                )
        }

        override suspend fun paint(call: PictureCall) = awake(call.count * 20 * 60_000L) { paint(route, call) }

        override suspend fun speak(call: SpeechCall) = awake {
            if (!addOns.installed(AddOn.NATURAL_VOICES)) ServerExtras.missing("The voice pack")
            val owner = Any()
            voices.retain(owner)
            try {
                val samples = voices.speak(call.text, call.language, call.speaker, call.speed) ?: throw ApiError(503, "model_unavailable", "The voice could not be used.")
                val wav = ByteArrayOutputStream().also { writeWav(samples, VoiceEngine.SAMPLE_RATE, it) }.toByteArray()
                if (call.wav) wav else wav.copyOfRange(WAV_HEADER, wav.size)
            } finally {
                voices.release(owner)
            }
        }

        override suspend fun embed(call: EmbeddingCall) = awake {
            val vectors = if (call.query) {
                val owner = Any()
                embedder.retain(owner)
                try { call.texts.map { embedder.question(it) ?: ServerExtras.missing("The document search model") } } finally { embedder.release(owner) }
            } else embedder.passages(call.texts)
            vectors ?: ServerExtras.missing("The document search model")
        }
    }

    private suspend fun pictures() = if (BuildConfig.IMAGE_STUDIO_PREVIEW) imageModels.observeModels().first() else emptyList()

    private suspend fun paint(route: ServerRoute, call: PictureCall): List<ByteArray> {
        val model = pictures().firstOrNull { apiModelId(it.manifest.id) == call.modelId }?.manifest ?: ServerExtras.missing("This image model")
        if (explicitRequest(call.prompt)) throw ApiError(400, "content_policy_violation", "This prompt is not allowed.")
        if (call.negative.isNotEmpty() && model.requiresGuidanceOne) throw ApiError(400, "invalid_request", "This image model does not use negative_prompt.")
        if (!withContext(Dispatchers.IO) { ImageSafetyWeights.isVerified(context) }) {
            throw ApiError(503, "model_unavailable", "Open Image Studio on the phone once to download its safety check.")
        }
        val ramMb = (MemoryUtils.totalRamBytes(context) / (1024 * 1024)).toInt()
        val base = studioRequest(model, call.prompt, call.seed?.toString().orEmpty(), StudioQuality.BALANCED, StudioStyle.NONE, benchmark = false)
        val request = base.copy(
            negativePrompt = call.negative, width = call.width ?: base.width, height = call.height ?: base.height, steps = call.steps ?: base.steps
        )
        val maker = PictureMaker(context, imageModels, reservation, ramMb)
        return try {
            route.lend {
                List(call.count) { index ->
                    onePicture(studioTimeLimitMs(request)) {
                        val file = maker.make(model.id, request.copy(seed = (request.seed + index) % (Int.MAX_VALUE.toLong() + 1)), check = true, object : PictureMaker.Watcher {})
                        try { withContext(Dispatchers.IO) { file.readBytes() } } finally { file.delete() }
                    }
                }
            }
        } catch (failure: ImageGenerationError) {
            throw failure.apiError()
        } catch (_: ImageModelTransferException) {
            throw ApiError(503, "model_unavailable", "The image model is in use or damaged.")
        } catch (_: StudioThermalLimit) {
            throw ApiError(503, "phone_too_hot", "The phone is too hot. Try again when it has cooled down.")
        } catch (_: ServerModelUnavailable) {
            throw ApiError(503, "model_unavailable", "The phone could not make room for the image model.")
        }
    }

    private suspend fun <T> awake(limitMs: Long = 185_000, work: suspend () -> T): T {
        val wake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TinyModels:AppServerExtras")
        wake.setReferenceCounted(false)
        wake.acquire(limitMs)
        return try { work() } finally { if (wake.isHeld) wake.release() }
    }

    private companion object { const val WAV_HEADER = 44 }
}

/** What a client can do about it. Never passes an engine's own words on. */
internal fun ImageGenerationError.apiError(): ApiError = when (this) {
    is ImageGenerationError.Rejected, is ImageGenerationError.AdjustmentRequired ->
        ApiError(400, "invalid_request", "This image model does not support this size or number of steps.")
    is ImageGenerationError.OutputBlocked -> ApiError(400, "content_policy_violation", "The picture did not pass the safety check.")
    is ImageGenerationError.SafetyUnavailable -> ApiError(503, "model_unavailable", "The safety check could not run.")
    is ImageGenerationError.LowRam -> ApiError(503, "low_memory", "The phone does not have enough free memory for this image model.")
    is ImageGenerationError.LowStorage -> ApiError(503, "low_storage", "The phone does not have enough free storage.")
    else -> ApiError(503, "model_unavailable", "The picture could not be made.")
}
