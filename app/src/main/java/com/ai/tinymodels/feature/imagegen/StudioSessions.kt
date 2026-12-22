package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ClampResult
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.RequestIssue
import com.ai.tinymodels.core.imagegen.clampRequest
import java.text.Normalizer
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class StudioError { LOW_RAM, STORAGE, INVALID, START, FAILED, BUSY, SERVER_SHARING, MODEL, BACKEND, HOT, FILE, SHARE, PROMPT, MISSING, OUTPUT_BLOCKED, SAFETY_UNAVAILABLE }
internal enum class StudioPhase { LOADING, GENERATING, CHECKING, CANCELLING, SAVING }

// Only public model ID and progress stage survive an attempt, never the input or recipe.
internal data class StudioFailureContext(val modelId: String, val phase: StudioPhase)

internal sealed interface StudioState {
    data object Idle : StudioState
    data class Active(
        val id: String,
        val startedNs: Long,
        val benchmark: Boolean,
        val totalSteps: Int,
        val step: Int = 0,
        val phase: StudioPhase = StudioPhase.LOADING,
        val modelId: String? = null,
    ) : StudioState
    data class Done(val imageId: String?, val elapsedMs: Long, val battery: Int?, val thermal: Int?) : StudioState
    data class Failed(val reason: StudioError, val attempt: StudioFailureContext? = null) : StudioState
    data object Cancelled : StudioState
}

internal class RenderJob(
    val modelId: String,
    val request: ImageGenerationRequest,
    val deviceRamMb: Int,
    val benchmark: Boolean,
)

// One in-memory mailbox per process. Intents carry a ticket only; process death cannot replay prompts.
internal val imageStudioSessions = StudioSessions()

internal class StudioSessions {
    private val mutableState = MutableStateFlow<StudioState>(StudioState.Idle)
    val state = mutableState.asStateFlow()
    private var pending: RenderJob? = null
    private var interrupt: (() -> Unit)? = null

    @Synchronized
    fun start(
        model: ImageModelManifest,
        request: ImageGenerationRequest,
        deviceRamMb: Int,
        benchmark: Boolean,
        launch: (String) -> Unit,
    ) {
        if (state.value is StudioState.Active) return
        val checked = clampRequest(request, model, deviceRamMb)
        val failure = when {
            checked is ClampResult.Blocked && checked.reason == RequestIssue.LOW_RAM -> StudioError.LOW_RAM
            checked !is ClampResult.Ready || checked.notes.isNotEmpty() -> StudioError.INVALID
            request.width != model.defaultWidth || request.height != model.defaultHeight -> StudioError.INVALID
            request.seed !in 0L..Int.MAX_VALUE.toLong() || request.negativePrompt.isNotEmpty() -> StudioError.INVALID
            explicitRequest(request.prompt) -> StudioError.PROMPT
            else -> null
        }
        if (failure != null) {
            mutableState.value = StudioState.Failed(failure)
            return
        }
        val id = UUID.randomUUID().toString()
        pending = RenderJob(model.id, request, deviceRamMb, benchmark)
        mutableState.value = StudioState.Active(id, System.nanoTime(), benchmark, request.steps, modelId = model.id)
        try {
            launch(id)
        } catch (_: RuntimeException) {
            finish(id, StudioState.Failed(StudioError.START))
        }
    }

    private fun active(id: String) = (state.value as? StudioState.Active)?.takeIf { it.id == id }

    @Synchronized
    fun claim(id: String): RenderJob? {
        active(id) ?: return null
        return pending.also { pending = null }
    }

    @Synchronized
    fun onCancel(id: String, signal: () -> Unit) {
        val current = active(id) ?: return
        if (current.phase == StudioPhase.CANCELLING) signal() else interrupt = signal
    }

    @Synchronized
    fun progress(id: String, step: Int) {
        val current = active(id) ?: return
        if (current.phase == StudioPhase.LOADING || current.phase == StudioPhase.GENERATING) {
            mutableState.value = current.copy(phase = StudioPhase.GENERATING, step = step)
        }
    }

    @Synchronized
    fun checking(id: String) {
        val current = active(id) ?: return
        if (current.phase == StudioPhase.GENERATING) {
            mutableState.value = current.copy(phase = StudioPhase.CHECKING, step = current.totalSteps)
        }
    }

    @Synchronized
    fun cancel(id: String) {
        val current = active(id) ?: return
        if (current.phase == StudioPhase.CANCELLING || current.phase == StudioPhase.SAVING) return
        if (pending != null) {
            finish(id, StudioState.Cancelled)
            return
        }
        mutableState.value = current.copy(phase = StudioPhase.CANCELLING)
        interrupt?.invoke()
    }

    // Linearize cancellation against the database commit. No Cancel affordance after this transition.
    @Synchronized
    fun beginSave(id: String): Boolean {
        val current = active(id) ?: return false
        if (current.phase == StudioPhase.CANCELLING || current.phase == StudioPhase.SAVING) return false
        interrupt = null
        mutableState.value = current.copy(phase = StudioPhase.SAVING)
        return true
    }

    @Synchronized
    fun finish(id: String, result: StudioState) {
        val current = active(id) ?: return
        val wasClaimed = pending == null
        pending = null
        interrupt = null
        mutableState.value = when {
            current.phase == StudioPhase.CANCELLING -> StudioState.Cancelled
            result is StudioState.Failed && wasClaimed ->
                result.copy(attempt = current.modelId?.let { StudioFailureContext(it, current.phase) })
            else -> result
        }
    }

    @Synchronized
    fun dismiss(result: StudioState) {
        if (result !is StudioState.Active) mutableState.compareAndSet(result, StudioState.Idle)
    }
}

// A narrow local rejection of explicit terms, not a full content classifier. No prompt leaves this process.
private val explicitTerms = Regex(
    """(?<![\p{L}])(?:n[\s._-]*u[\s._-]*d[\s._-]*e[s]?|nudity|naked|porn[\p{L}]*|sex(?:ual)?|nsfw|csam|hentai|lolicon|shota(?:con)?|nack[t][\p{L}]*|desnud[ao]s?|nu(?:e|es|s)?|nudité|порн[\p{L}]*|обнаж[\p{L}]*)(?![\p{L}])|色情|裸[体婦]|ヌード|ポルノ|निर्वस्त्र|नग्न|अश्लील|நிர்வாண|ஆபாச""",
)
internal fun explicitRequest(prompt: String) =
    explicitTerms.containsMatchIn(Normalizer.normalize(prompt, Normalizer.Form.NFKC).lowercase())

// Budget at least 1.25 GiB for the tested ~913 MiB SDXS path plus Android's reclaim threshold.
internal fun studioHeadroom(available: Long, threshold: Long, low: Boolean, weights: Long): Boolean =
    ImageModelFitPolicy.hasHeadroom(available, threshold, low, weights)

