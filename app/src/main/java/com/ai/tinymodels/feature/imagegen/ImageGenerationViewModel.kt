package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.feature.chat.util.ImageAttachmentProcessor
import com.ai.tinymodels.core.imagegen.supportsStartImage
import com.ai.tinymodels.core.imagegen.StartImage
import java.io.IOException
import android.net.Uri
import android.graphics.Rect
import android.graphics.Paint
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.IMAGE_GENERATION_WORKSPACE_BYTES
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.core.imagegen.ImageGpuRecovery
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.ImageModelDownloadChoice
import com.ai.tinymodels.core.imagegen.ImageSafetyWeights
import com.ai.tinymodels.core.imagegen.requiredFreeBytes
import com.ai.tinymodels.core.inference.ImageRuntimeAccess
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.feature.server.isAppServerSharing
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
internal class ImageGenerationViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val models: ImageModelRepository,
    private val images: GeneratedImageRepository,
    private val preferences: SettingsRepository,
    private val native: ModelManager,
    private val gpuRecovery: ImageGpuRecovery,
) : ViewModel() {
    private val sessions = imageStudioSessions
    val state = sessions.state
    val deviceRamMb = (MemoryUtils.totalRamBytes(context) / (1024 * 1024)).toInt()
    val keepAwake = preferences.settings.map { it.keepScreenOn }
    val imagePreferVulkan = preferences.settings.map { it.imagePreferVulkan && !gpuRecovery.hasAbandonedAttempt() }

    val gpuNotice get() = gpuRecovery.notice

    fun setImagePreferVulkan(enabled: Boolean) {
        if (busy || state.value is StudioState.Active) return
        busy = true
        viewModelScope.launch {
            try {
                gpuRecovery.recoverAfterCrash { preferences.setImagePreferVulkan(false) }
                // Kept even while the GPU is blocked: it counts again after the app starts anew.
                preferences.setImagePreferVulkan(enabled)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The UI is driven by the persisted value; never show an unsaved choice.
                error = StudioError.FILE
            } finally {
                busy = false
            }
        }
    }
    var error by mutableStateOf<StudioError?>(null)
        private set
    private val installedIds = MutableStateFlow<List<String>?>(null)
    val installed = installedIds.asStateFlow()
    var installedManifests by mutableStateOf<List<ImageModelManifest>>(emptyList())
        private set
    private var preferredManifest by mutableStateOf<ImageModelManifest?>(null)

    suspend fun manifest(id: String): ImageModelManifest? =
        installedManifests.firstOrNull { it.id == id } ?: models.resolveManifest(id)
    var installedReadFailed by mutableStateOf(false)
        private set

    /** Restart a failed Room observation; never turn an unknown installation state into an empty list. */
    fun retryInstalledModels() {
        if (!installedReadFailed) return
        installedReadFailed = false
        if (error == StudioError.MODEL) error = null
        observeInstalledModels()
    }

    private fun observeInstalledModels() {
        viewModelScope.launch {
            models.observeModels()
                .catch {
                    installedReadFailed = true
                    installedIds.value = null
                    installedManifests = emptyList()
                    if (error == null) error = StudioError.MODEL
                }
                .collect { rows ->
                    installedManifests = rows.map { it.manifest }
                    installedIds.value = rows.map { it.id }
                }
        }
    }

    // Deliberately never put the prompt into SavedStateHandle, Android intents, logs or preferences.
    var prompt by mutableStateOf("")
        private set
    var seed by mutableStateOf("")
        private set
    var quality by mutableStateOf(StudioQuality.BALANCED)
        private set
    var style by mutableStateOf(StudioStyle.NONE)
        private set
    var settings by mutableStateOf(StudioSettings())
        private set
    /** Kept in memory only, like the prompt. */
    var startPicture by mutableStateOf<Bitmap?>(null)
        private set
    var startPictureFailed by mutableStateOf(false)
        private set
    private var selection by mutableStateOf(StudioModelSelection())
    val chosen: ImageModelManifest? get() = selection.currentId?.let { id ->
        installedManifests.firstOrNull { it.id == id }
            ?: preferredManifest?.takeIf { it.id == id }
            ?: ImageModelCatalog.find(id)
    }
    private var consumedPreferredId: String? = null
    var device by mutableStateOf<ImageDeviceSnapshot?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    private var downloadStorageBlock: DownloadStorageBlock? = null
    var recheckingStorage by mutableStateOf(false)
        private set

    private class DownloadStorageBlock(val bytesNeeded: Long)
    var runtimeBlocker by mutableStateOf<ImageRuntimeAccess?>(null)
        private set
    private var pendingRender: PendingRender? = null
    var safetySetupRequired by mutableStateOf(false)
        private set
    var safetyDownloadPercent by mutableStateOf<Int?>(null)
        private set
    var safetyDownloadFailed by mutableStateOf(false)
        private set
    private var safetyDownload: Job? = null

    fun downloadSafetyWeights() {
        if (!safetySetupRequired || safetyDownload?.isCompleted == false) return
        safetyDownloadFailed = false
        safetyDownloadPercent = 0
        safetyDownload = viewModelScope.launch {
            try {
                ImageSafetyWeights.download(context) { bytes ->
                    val percent = (bytes * 100 / ImageSafetyWeights.BYTES).toInt().coerceIn(0, 100)
                    if (safetyDownloadPercent != percent) safetyDownloadPercent = percent
                }
                // Keep the draft; starting a render still requires a visible user tap.
                safetySetupRequired = false
            } catch (_: TimeoutCancellationException) {
                safetyDownloadFailed = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                safetyDownloadFailed = true
            } finally {
                safetyDownloadPercent = null
            }
        }
    }

    fun dismissSafetySetup() {
        safetySetupRequired = false
        safetyDownload?.cancel()
    }

    private data class PendingRender(
        val model: ImageModelManifest,
        val request: ImageGenerationRequest,
        val benchmark: Boolean,
        val count: Int,
    )

    init {
        if (com.ai.tinymodels.BuildConfig.IMAGE_STUDIO_VULKAN) viewModelScope.launch {
            try {
                gpuRecovery.recoverAfterCrash { preferences.setImagePreferVulkan(false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The marker continues to block GPU even if the preference store is unavailable.
            }
        }
        sessions.dismiss(state.value)
        observeInstalledModels()
        viewModelScope.launch {
            installed.collect { verified -> if (verified != null) selection = selection.afterInstall(verified) }
        }
    }

    suspend fun refreshDevice() {
        device = withContext(Dispatchers.IO) { context.imageDeviceSnapshot() }
        if (state.value !is StudioState.Active) readRuntimeAccess()
    }

    /** Refresh capacity without automatically rerunning a download or generation. */
    suspend fun recheckStorage() {
        if (recheckingStorage || busy) return
        recheckingStorage = true
        try {
            val download = downloadStorageBlock
            val failedRun = (state.value as? StudioState.Failed)?.takeIf { it.reason == StudioError.STORAGE }
            refreshDevice()
            val free = device?.freeStorageBytes ?: return
            if (download != null && downloadStorageBlock === download && error == StudioError.STORAGE &&
                free >= download.bytesNeeded) {
                downloadStorageBlock = null
                error = null
            }
            if (failedRun != null && free >= IMAGE_GENERATION_WORKSPACE_BYTES) sessions.dismiss(failedRun)
        } finally {
            recheckingStorage = false
        }
    }

    private fun readRuntimeAccess(): ImageRuntimeAccess = (
        if (isAppServerSharing() || native.isAppServerReserved) ImageRuntimeAccess.SERVER else native.imageRuntimeAccess()
    ).also { runtimeBlocker = it.takeUnless { access -> access == ImageRuntimeAccess.AVAILABLE } }

    fun refreshServerBlocker(sharing: Boolean) {
        if (sharing) {
            runtimeBlocker = ImageRuntimeAccess.SERVER
        } else if (runtimeBlocker == ImageRuntimeAccess.SERVER && !native.isAppServerReserved) {
            runtimeBlocker = null
            if (error == StudioError.SERVER_SHARING) error = null
        }
    }

    private fun blockedByServer(): Boolean {
        if (!isAppServerSharing() && !native.isAppServerReserved) return false
        runtimeBlocker = ImageRuntimeAccess.SERVER
        pendingRender = null
        error = StudioError.SERVER_SHARING
        return true
    }

    fun fit(model: ImageModelManifest, ready: Boolean, remainingBytes: Long? = null): ImageModelFit? {
        val snapshot = device ?: return null
        return ImageModelFitPolicy.evaluate(
            model, snapshot, installed = ready, remainingTransferBytesWithReserve = remainingBytes,
        )
    }

    /** Whether a download may start; total RAM is checked when the model loads, not here. */
    fun downloadFit(model: ImageModelManifest, ready: Boolean, remainingBytes: Long? = null): ImageModelFit? {
        val snapshot = device ?: return null
        return ImageModelFitPolicy.downloadFit(
            model, snapshot, installed = ready, remainingTransferBytesWithReserve = remainingBytes,
        )
    }

    fun preferred(id: String?) {
        if (id == null || consumedPreferredId == id) return
        consumedPreferredId = id
        viewModelScope.launch {
            try {
                val chosen = manifest(id)
                if (consumedPreferredId == id) {
                    if (chosen != null) select(chosen) else error = StudioError.MODEL
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (consumedPreferredId == id) error = StudioError.MODEL
            }
        }
    }

    fun observeDownload(id: String) = models.observeDownloadStatus(id)

    fun download(choice: ImageModelDownloadChoice) = operation {
        refreshDevice()
        val id = choice.manifest.id
        val status = models.observeDownloadStatus(id).first()
        val available = downloadFit(choice.manifest, false, status.requiredFreeBytes)
        if (available?.allowsTransfer != true) {
            error = when (available) {
                ImageModelFit.INSUFFICIENT_STORAGE -> {
                    downloadStorageBlock = DownloadStorageBlock(status.requiredFreeBytes ?: choice.manifest.requiredFreeBytes())
                    StudioError.STORAGE
                }
                ImageModelFit.INSUFFICIENT_RAM -> StudioError.LOW_RAM
                else -> StudioError.BACKEND
            }
            return@operation
        }
        // Do not change the draft or start rendering. Only the verified model observer may select it.
        selection = selection.copy(pendingId = id)
        try {
            models.download(id, choice.license.id)
        } catch (failure: Exception) {
            if (selection.pendingId == id) selection = selection.copy(pendingId = null)
            throw failure
        }
    }

    fun pauseDownload(id: String) = operation { models.pauseDownload(id) }

    fun cancelDownload(id: String) = operation {
        models.cancelDownload(id)
        if (selection.pendingId == id) selection = selection.copy(pendingId = null)
        refreshDevice()
    }

    fun observeImage(id: String) = images.observe(id)
    fun benchmark(id: String) = images.observeBenchmark(id)
    suspend fun shareUri(id: String) = images.shareUri(id)
    fun updatePrompt(text: String) {
        if (text.length <= 4096 && '\u0000' !in text) {
            prompt = text
            clearError()
        }
    }

    fun updateSeed(text: String) {
        if (text.isEmpty() || text.length <= 10 && text.all { it in '0'..'9' }) {
            seed = text
            clearError()
        }
    }

    fun randomize() = updateSeed(Random.nextInt(Int.MAX_VALUE).toString())

    fun updateSettings(change: (StudioSettings) -> StudioSettings) {
        settings = change(settings)
        clearError()
    }

    fun updateNegative(text: String) {
        if (text.length <= STUDIO_PROMPT_LIMIT && '\u0000' !in text) updateSettings { it.copy(negative = text) }
    }

    /** Everything in the advanced card and the shape; the number of pictures is not the model's business. */
    fun useModelSettings() = updateSettings { StudioSettings(count = it.count, strength = it.strength) }

    fun pickStartPicture(uri: Uri) = openStartPicture {
        context.contentResolver.openInputStream(uri)?.use { it.readAtMost(MAX_PHOTO_BYTES) }
    }

    /** Works on from a finished picture. */
    fun changePicture(id: String) = openStartPicture { images.get(id)?.file?.readBytes() }

    private fun openStartPicture(read: suspend () -> ByteArray?) {
        clearError()
        viewModelScope.launch {
            val picture = withContext(Dispatchers.IO) {
                try {
                    read()?.let { ImageAttachmentProcessor.decodeAndProcess(it, 1024) }?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                } catch (_: OutOfMemoryError) {
                    null
                }
            }
            startPictureFailed = picture == null
            if (picture != null) startPicture = picture
        }
    }

    fun removeStartPicture() {
        startPicture = null
        startPictureFailed = false
        clearError()
    }

    fun updateQuality(value: StudioQuality) {
        quality = value
        // A preset is a number of steps, so it replaces one chosen by hand.
        settings = settings.copy(steps = null)
        clearError()
    }

    fun updateStyle(value: StudioStyle) {
        style = value
        clearError()
    }

    /** Writes a metadata-free copy to the phone's Pictures/TinyModels album. */
    suspend fun saveToPhone(id: String) = images.saveToPhone(id)

    /** Another take on the same prompt: a fresh random seed, everything else unchanged. */
    fun tryAgain(model: ImageModelManifest) {
        if (blockedByServer()) return
        seed = ""
        generate(model, benchmark = false)
    }
    fun select(model: ImageModelManifest) {
        preferredManifest = model
        selection = selection.choose(model.id)
        clearError()
    }

    fun clearError() {
        downloadStorageBlock = null
        pendingRender = null
        error = null
        val last = state.value
        if (last is StudioState.Failed || last is StudioState.Cancelled) sessions.dismiss(last)
    }

    fun reuse(id: String, preserveSeed: Boolean = true) = operation {
        val image = images.get(id)
        val model = image?.let { models.resolveManifest(it.modelId) }
        if (image == null || model == null) {
            error = StudioError.MISSING
            return@operation
        }
        preferredManifest = model
        selection = selection.choose(model.id)
        prompt = image.request.prompt
        seed = if (preserveSeed) image.request.seed.toString() else ""
        // The saved prompt already contains any style, so do not append it a second time.
        style = StudioStyle.NONE
        quality = studioQualityFor(model, image.request.steps)
        settings = image.request.studioSettings(model)
        startPicture = null
        sessions.dismiss(state.value)
    }

    fun remove(id: String) = operation {
        models.delete(id)
        if (selection.currentId == id) selection = selection.copy(currentId = null)
        refreshDevice()
    }

    private fun operation(body: suspend () -> Unit) {
        if (busy || state.value is StudioState.Active) return
        clearError()
        busy = true
        viewModelScope.launch {
            try {
                body()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.studioError()
            } finally {
                busy = false
            }
        }
    }

    fun generate(model: ImageModelManifest, benchmark: Boolean) {
        if (busy || state.value is StudioState.Active || blockedByServer()) return
        error = null
        if (installed.value?.contains(model.id) != true) {
            error = StudioError.MODEL
            return
        }
        val request = studioRequest(model, prompt, seed, quality, style, benchmark, settings = settings)
        val start = startPicture.takeIf { !benchmark && model.supportsStartImage }
        val withStart = if (start == null) request else request.copy(startImage = startImage(start, request.width, request.height, settings.strength))
        checkRuntimeThenStart(PendingRender(model, withStart, benchmark, if (benchmark) 1 else settings.count), releaseIdle = false)
    }

    fun releaseIdleModelAndRetry() {
        if (runtimeBlocker != ImageRuntimeAccess.CACHED_TEXT_MODEL) return
        checkRuntimeThenStart(pendingRender, releaseIdle = true)
    }

    /** Never start the foreground service until the active owner can admit a request. */
    private fun checkRuntimeThenStart(render: PendingRender?, releaseIdle: Boolean) {
        if (busy || state.value is StudioState.Active) return
        busy = true
        viewModelScope.launch {
            try {
                if (blockedByServer()) return@launch
                if (releaseIdle && !native.releaseIdleTextModelForImages()) {
                    error = if (readRuntimeAccess() == ImageRuntimeAccess.SERVER) StudioError.SERVER_SHARING else StudioError.BUSY
                    return@launch
                }
                if (releaseIdle) refreshDevice()
                // An idle text model has no chat or game left, so free it without asking.
                if (!releaseIdle && readRuntimeAccess() == ImageRuntimeAccess.CACHED_TEXT_MODEL &&
                    native.releaseIdleTextModelForImages()
                ) refreshDevice()
                val access = readRuntimeAccess()
                if (access != ImageRuntimeAccess.AVAILABLE) {
                    pendingRender = render.takeUnless { access == ImageRuntimeAccess.SERVER }
                    error = if (access == ImageRuntimeAccess.SERVER) StudioError.SERVER_SHARING else StudioError.BUSY
                    return@launch
                }

                pendingRender = null
                error = null
                if (render != null && !withContext(Dispatchers.IO) { ImageSafetyWeights.isVerified(context) }) {
                    safetyDownloadFailed = false
                    safetySetupRequired = true
                    return@launch
                }
                if (blockedByServer()) return@launch
                val last = state.value
                if (last is StudioState.Failed || last is StudioState.Cancelled) sessions.dismiss(last)
                render?.let {
                    sessions.start(it.model, it.request, deviceRamMb, it.benchmark, it.count) { id ->
                        val intent = Intent(context, ImageGenerationService::class.java)
                            .setData(ImageGenerationService.ticket(id))
                        checkNotNull(ContextCompat.startForegroundService(context, intent))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.studioError()
            } finally {
                busy = false
            }
        }
    }

    fun cancel(id: String) = sessions.cancel(id)

    companion object {
        private const val MAX_PHOTO_BYTES = 40 * 1024 * 1024

        // Same prompt and seed on every locale/device. Never take benchmark prompts from user history.
        const val BENCHMARK_PROMPT = "A red bicycle beside a clear lake at sunrise, pine trees, soft light"
    }
}

/** The middle of the photo in exactly the size of the picture to make. */
private fun startImage(photo: Bitmap, width: Int, height: Int, strength: Float): StartImage {
    val box = centerCrop(photo.width, photo.height, width, height)
    val fitted = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    // White behind transparent parts: they would turn black otherwise.
    Canvas(fitted).apply {
        drawColor(Color.WHITE)
        drawBitmap(photo, Rect(box.left, box.top, box.left + box.width, box.top + box.height), Rect(0, 0, width, height),
            Paint(Paint.FILTER_BITMAP_FLAG))
    }
    val colors = IntArray(width * height)
    fitted.getPixels(colors, 0, width, 0, 0, width, height)
    fitted.recycle()
    return StartImage(rgbBytes(colors), strength)
}

/** Null when the stream is longer than [limit]. */
private fun java.io.InputStream.readAtMost(limit: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return out.toByteArray()
        if (out.size() + count > limit) return null
        out.write(buffer, 0, count)
    }
}
