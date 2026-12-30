package com.ai.tinymodels.core.inference

import android.content.ComponentCallbacks2
import android.content.Context
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.InferenceError
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.ImageRuntimeReservation
import com.ai.tinymodels.core.inference.runtime.ChatSession
import com.ai.tinymodels.core.inference.runtime.ChatTurn
import com.ai.tinymodels.core.inference.runtime.ModelRuntime
import com.ai.tinymodels.core.inference.runtime.RuntimeInitRequest
import com.ai.tinymodels.core.inference.runtime.RuntimeRegistry
import com.ai.tinymodels.core.inference.runtime.SessionRequest
import com.ai.tinymodels.core.inference.runtime.SessionInputBudget
import com.ai.tinymodels.core.inference.runtime.SharedModelChatSession
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.EngineLoadConfig
import com.ai.tinymodels.domain.model.LoadedModel
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-wide façade over the model-running layer.
 *
 * The format-specific native work lives in [ModelRuntime]s (LiteRT-LM for
 * `.litertlm`, GGUF/llama.cpp for `.gguf`, dispatched by [RuntimeRegistry]);
 * this class owns the product-level policy that is identical for all of them:
 *
 * Memory contract:
 *  - A diffusion lease never overlaps an initialized or loading text runtime.
 *  - Loading a new text model swaps runtimes atomically: the new handle is fully
 *    initialized BEFORE the old one is closed, so a failed load never leaves
 *    the app with no working model. GGUF must release its weights first because
 *    an unacknowledged native call can outlive [unloadModel].
 *  - [unloadModel] requests release; a deferred native close blocks new runtime
 *    ownership and mapped storage mutations until the registry verifies release.
 *  - [onTrimMemory] releases the model under system memory pressure.
 *
 * The loaded model lives independently of any ViewModel, so configuration
 * changes and navigation never trigger an expensive reload.
 */
@Singleton
class ModelManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val runtimeRegistry: RuntimeRegistry
) : ImageRuntimeReservation {
    companion object {
        private const val TAG = "ModelManager"
        const val DEFAULT_MAX_TOKENS = 2048
    }

    /** High-level lifecycle of the loaded model, surfaced to the UI. */
    sealed interface EngineState {
        data object Idle : EngineState
        data class Loading(val modelId: String) : EngineState
        data class Ready(val model: LoadedModel) : EngineState
        data class Error(val modelId: String, val error: InferenceError) : EngineState
    }

    /** Model loading progress stages. */
    enum class ModelLoadStage {
        INITIALIZING,
        LOADING_WEIGHTS,
        READY
    }

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private var runtime: ModelRuntime? = null
    private var activeConfig: EngineLoadConfig? = null
    @Volatile private var appServerOwner: Any? = null
    internal val isAppServerReserved: Boolean get() = appServerOwner != null
    // Room leases are independent; opening another room must not invalidate an in-flight turn.
    private val borrowedRooms = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
    private var imageOwner: Any? = null
    private var serverLent = false
    private var chatOwner: Any? = null
    private var residentModelId: String? = null
    private val retainedTextWork = mutableSetOf<Job>()
    private val retainedBenchmarkWork = mutableSetOf<Job>()

    /** Benchmark and App Server cannot acquire the runtime in the same start race. */
    internal suspend fun retainBenchmarkWork(lifetime: Job): Boolean = mutex.withLock {
        if (appServerOwner != null || imageOwner != null || nativeClosePendingLocked() ||
            lifetime.isCompleted || hasRetainedBenchmarkWork()
        ) return@withLock false
        hasRetainedTextWork()
        if (retainedBenchmarkWork.add(lifetime)) releaseWhenDone(lifetime)
        true
    }

    private fun hasRetainedBenchmarkWork(): Boolean {
        retainedBenchmarkWork.removeAll { it.isCompleted }
        return retainedBenchmarkWork.isNotEmpty()
    }

    /** Protect a game between turns or a benchmark between runs until the scope has fully drained. */
    internal suspend fun retainTextWork(lifetime: Job) {
        mutex.withLock {
            hasRetainedTextWork()
            if (!lifetime.isCompleted && retainedTextWork.add(lifetime)) releaseWhenDone(lifetime)
        }
    }

    /**
     * A game or benchmark never leaves its model resident: once its lifetime ends (the screen
     * closed, the run finished) the model is unloaded unless a chat, the App Server, an image
     * job or other retained work still uses it. This mirrors a chat room closing.
     */
    private fun releaseWhenDone(lifetime: Job) {
        scope.launch {
            lifetime.join()
            mutex.withLock {
                if (runtime == null || chatOwner != null || appServerOwner != null || imageOwner != null ||
                    borrowedRooms.isNotEmpty() || hasRetainedTextWork()
                ) return@withLock
                TinyLog.i(TAG, "Releasing a model nothing uses any more")
                unloadLocked()
            }
        }
    }

    private fun hasRetainedTextWork(): Boolean {
        retainedTextWork.removeAll { it.isCompleted }
        return retainedTextWork.isNotEmpty() || hasRetainedBenchmarkWork()
    }

    internal fun imageRuntimeAccess(): ImageRuntimeAccess {
        if (!mutex.tryLock()) return ImageRuntimeAccess.BUSY
        return try {
            imageRuntimeAccessLocked()
        } finally {
            mutex.unlock()
        }
    }

    private fun nativeClosePendingLocked(): Boolean = runtimeRegistry.hasResidentRuntimeOtherThan(runtime)

    private fun imageRuntimeAccessLocked(): ImageRuntimeAccess = when {
        appServerOwner != null && !serverLent -> ImageRuntimeAccess.SERVER
        // A game waiting for its next turn keeps no model of its own while the server runs.
        serverLent && imageOwner == null && !nativeClosePendingLocked() -> ImageRuntimeAccess.AVAILABLE
        imageOwner != null || nativeClosePendingLocked() || hasRetainedTextWork() -> ImageRuntimeAccess.BUSY
        chatOwner != null -> ImageRuntimeAccess.CHAT
        runtime != null -> ImageRuntimeAccess.CACHED_TEXT_MODEL
        else -> ImageRuntimeAccess.AVAILABLE
    }

    /** Studio calls this on Generate and from its retry button. Recheck under the same lock as every native load. */
    internal suspend fun releaseIdleTextModelForImages(): Boolean {
        if (!mutex.tryLock()) return false
        return try {
            when (imageRuntimeAccessLocked()) {
                ImageRuntimeAccess.AVAILABLE -> true
                ImageRuntimeAccess.CACHED_TEXT_MODEL -> {
                    unloadLocked()
                    imageRuntimeAccessLocked() == ImageRuntimeAccess.AVAILABLE
                }
                else -> false
            }
        } finally {
            mutex.unlock()
        }
    }

    /** The requesting room owns its session; only free weights that still belong to that room. */
    internal suspend fun releaseChatForImages(
        owner: Any,
        discardSession: (releasedModelId: String?, releasedPath: String?) -> Unit,
    ): Boolean {
        if (!mutex.tryLock()) return false
        return try {
            if (appServerOwner != null || imageOwner != null || nativeClosePendingLocked() ||
                hasRetainedTextWork() || (chatOwner != null && chatOwner !== owner)
            ) return false
            val release = chatOwner === owner
            val id = residentModelId.takeIf { release }
            val path = activeConfig?.modelPath.takeIf { release }
            withContext(NonCancellable) {
                withContext(dispatchers.io) { discardSession(id, path) }
                !release || unloadLocked()
            }
        } finally {
            mutex.unlock()
        }
    }

    /** Claim native memory without evicting an existing model or waiting for a busy operation. */
    override suspend fun tryAcquire(owner: Any): Boolean {
        currentCoroutineContext().ensureActive()
        if (!mutex.tryLock()) return false
        try {
            if (imageRuntimeAccessLocked() != ImageRuntimeAccess.AVAILABLE) return false
            imageOwner = owner
            return true
        } finally {
            mutex.unlock()
        }
    }

    /** The image engine calls this only after its native work has stopped and its handle is closed. */
    override suspend fun release(owner: Any) = mutex.withLock {
        if (imageOwner === owner) imageOwner = null
    }

    /** App Server does not take over an engine owned by an open chat or benchmark. */
    internal suspend fun reserveForAppServer(owner: Any): Boolean = mutex.withLock {
        if (imageOwner != null || appServerOwner != null || runtime != null ||
            nativeClosePendingLocked() || hasRetainedBenchmarkWork()
        ) return@withLock false
        appServerOwner = owner
        true
    }

    /** The server's text model leaves the memory so that one picture can be made. Only the server's owner can do this. */
    internal suspend fun lendServerEngine(owner: Any): Boolean = mutex.withLock {
        if (appServerOwner !== owner || imageOwner != null) return@withLock false
        if (!unloadLocked()) return@withLock false
        serverLent = true
        true
    }

    internal suspend fun takeServerEngineBack(owner: Any) = mutex.withLock {
        if (appServerOwner === owner) serverLent = false
    }

    internal suspend fun releaseAppServer(owner: Any) = mutex.withLock {
        if (appServerOwner !== owner) return@withLock
        try {
            withContext(dispatchers.io) { runtime?.close() }
        } finally {
            clearRuntimeLocked()
            borrowedRooms.clear()
            appServerOwner = null
            serverLent = false
        }
    }

    private val _engineState = MutableStateFlow<EngineState>(EngineState.Idle)
    val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

    val isModelLoaded: Boolean get() = runtime?.isInitialized == true
    val loadedModelId: String? get() = (engineState.value as? EngineState.Ready)?.model?.modelId

    /** The maxNumTokens the live model was actually loaded with, if any. */
    val activeMaxNumTokens: Int?
        get() = (engineState.value as? EngineState.Ready)?.model?.maxNumTokens

    /** True when the live model was built with a vision encoder + image slots. */
    val isVisionModelLoaded: Boolean
        get() = (engineState.value as? EngineState.Ready)?.model?.visionEnabled == true

    /** True when the live runtime can execute model-callable tools (LiteRT-LM only today). */
    val activeRuntimeSupportsTools: Boolean
        get() = runtime?.supportsToolCalling == true

    /** The format the live runtime executes, if any (`.litertlm`, `.task`, ...). */
    val activeRuntimeFormat: ModelFormat?
        get() = runtime?.format

    /**
     * Load [modelFile] with the given backend preference + token budget.
     *
     * Guards available RAM up-front, tries GPU (if requested) then CPU, and
     * only swaps the live runtime after a successful initialize. Formats
     * without a registered runtime fail fast with an actionable message.
     */
    suspend fun loadModel(
        modelId: String,
        modelFile: File,
        backend: BackendPreference,
        maxNumTokens: Int = DEFAULT_MAX_TOKENS,
        cacheDir: File = context.cacheDir,
        chatOwner: Any? = null,
        autoSizeContext: Boolean = true,
        onProgress: ((Float, ModelLoadStage) -> Unit)? = null
    ): AppResult<LoadedModel> =
        loadOwnedModel(modelId, modelFile, backend, maxNumTokens, cacheDir, null, chatOwner, autoSizeContext, onProgress)

    internal suspend fun loadForAppServer(modelId: String, modelFile: File, owner: Any): AppResult<LoadedModel> =
        loadOwnedModel(
            modelId, modelFile, BackendPreference.AUTO, DEFAULT_MAX_TOKENS,
            context.cacheDir, owner, null, autoSizeContext = true, onProgress = null
        )

    private suspend fun loadOwnedModel(
        modelId: String,
        modelFile: File,
        backend: BackendPreference,
        maxNumTokens: Int,
        cacheDir: File,
        appServerOwner: Any?,
        chatOwner: Any?,
        autoSizeContext: Boolean,
        onProgress: ((Float, ModelLoadStage) -> Unit)?,
    ): AppResult<LoadedModel> = mutex.withLock {
        if (imageOwner != null || nativeClosePendingLocked()) {
            return@withLock AppResult.Error(AppError.Unknown(context.getString(R.string.server_model_busy)))
        }
        if (this.appServerOwner !== appServerOwner) {
            if (appServerOwner == null && chatOwner != null &&
                this.appServerOwner?.let { hasServerPermit(it) } == true && hasLoadedFileLocked(modelFile)
            ) {
                val loaded = (_engineState.value as EngineState.Ready).model
                borrowedRooms.add(chatOwner)
                onProgress?.invoke(1f, ModelLoadStage.READY)
                return@withLock AppResult.Success(loaded.copy(modelId = modelId))
            }
            if (chatOwner != null) borrowedRooms.remove(chatOwner)
            return@withLock AppResult.Error(AppError.Unknown(context.getString(R.string.server_stop)))
        }
        if (appServerOwner != null && runtime != null) {
            if (hasLoadedFileLocked(modelFile)) {
                return@withLock AppResult.Success((_engineState.value as EngineState.Ready).model)
            }
            // A mobile server must never briefly hold two model weights. Admission is exclusive
            // and no persistent native room session survives a turn in server mode.
            if (!unloadLocked()) {
                return@withLock AppResult.Error(AppError.Unknown(context.getString(R.string.server_model_busy)))
            }
        }
        if (!modelFile.exists()) {
            val error = InferenceError.ModelFileMissing("Missing: ${modelFile.absolutePath}")
            _engineState.value = EngineState.Error(modelId, error)
            return AppResult.Error(error.asAppError())
        }

        // Dispatch by file format. Formats without a runtime (raw `.tflite`,
        // GGUF — planned for later) would fail deep inside a native engine
        // with an opaque error — fail fast with an actionable message instead.
        val format = ModelFormat.fromFileName(modelFile.name)
        val target = runtimeRegistry.runtimeFor(format)
        if (target == null) {
            val error = InferenceError.UnsupportedFormat(format.displayName)
            _engineState.value = EngineState.Error(modelId, error)
            return AppResult.Error(error.asAppError())
        }

        // A GGUF stop can outlive its session. Close it before opening a different
        // backend, then wait for the registry to allow a retry if close is deferred.
        if (runtime?.format == ModelFormat.GGUF && target !== runtime && !unloadLocked()) {
            return@withLock AppResult.Error(AppError.Unknown(context.getString(R.string.server_model_busy)))
        }

        // Pre-load memory guard.
        val snapshot = MemoryUtils.snapshot(context)
        val required = MemoryUtils.requiredBytesForModel(modelFile)
        if (!MemoryUtils.hasHeadroom(snapshot, required)) {
            val error = InferenceError.OutOfMemory(
                "Need ~${required / (1024 * 1024)}MB free, have ${snapshot.availableBytes / (1024 * 1024)}MB"
            )
            _engineState.value = EngineState.Error(modelId, error)
            return AppResult.Error(error.asAppError())
        }

        val stateBeforeLoad = _engineState.value
        _engineState.value = EngineState.Loading(modelId)
        onProgress?.invoke(0.1f, ModelLoadStage.INITIALIZING)

        // Vision is opt-in per runtime AND per file: only the LiteRT-LM
        // runtime can drive a vision backend, and only models that actually
        // ship an encoder can back it (file inspection happens off the main
        // thread — callers invoke loadModel off the main thread).
        val visionSupported = target.detectVisionSupport(modelFile)
        TinyLog.i(
            TAG,
            "Runtime ${target.format.displayName} selected for $modelId " +
                "(vision=$visionSupported, tools=${target.supportsToolCalling})"
        )

        val backendsToTry: List<BackendPreference> = when (backend) {
            BackendPreference.CPU -> listOf(BackendPreference.CPU)
            BackendPreference.GPU, BackendPreference.AUTO -> listOf(
                BackendPreference.GPU,
                BackendPreference.CPU
            )
        }

        var lastFailure: InferenceError? = null
        for (preference in backendsToTry) {
            onProgress?.invoke(0.3f, ModelLoadStage.INITIALIZING)
            // First attempt uses vision only when the model supports it.
            var visionThisTry = visionSupported
            while (true) {
                try {
                    target.initialize(
                        RuntimeInitRequest(
                            modelFile = modelFile,
                            backend = preference,
                            maxNumTokens = maxNumTokens,
                            cacheDir = cacheDir,
                            enableVision = visionThisTry,
                            contextMemory = snapshot.takeIf { autoSizeContext }
                        )
                    )
                    onProgress?.invoke(0.5f, ModelLoadStage.LOADING_WEIGHTS)
                    // Swap: close the previous runtime only after the new one
                    // is ready (same-runtime reloads swap internally).
                    val previous = runtime
                    runtime = target
                    this.chatOwner = chatOwner
                    residentModelId = modelId
                    // Both inference runtimes can select a different size at load time.
                    val actualMaxTokens = target.extractedMaxTokens() ?: maxNumTokens
                    activeConfig = EngineLoadConfig(
                        modelPath = modelFile.absolutePath,
                        backend = preference,
                        maxNumTokens = actualMaxTokens,
                        cacheDir = cacheDir.absolutePath,
                        visionEnabled = visionThisTry
                    )
                    if (previous != null && previous !== target) {
                        withContext(NonCancellable) { withContext(dispatchers.io) { previous.close() } }
                    }

                    val loaded = LoadedModel(modelId, preference, actualMaxTokens, visionThisTry)
                    _engineState.value = EngineState.Ready(loaded)
                    onProgress?.invoke(1.0f, ModelLoadStage.READY)
                    TinyLog.i(
                        TAG,
                        "Loaded $modelId on $preference via ${target.format.displayName} " +
                            "(maxTokens=$actualMaxTokens, vision=$visionThisTry)"
                    )
                    return AppResult.Success(loaded)
                } catch (cancellation: CancellationException) {
                    if (runtime !== target) {
                        closeUninstalledRuntime(target)
                        _engineState.value = stateBeforeLoad
                    }
                    throw cancellation
                } catch (throwable: Throwable) {
                    if (runtime !== target) closeUninstalledRuntime(target)
                    // Self-heal a wrong vision guess: if we enabled vision and
                    // the native side reports a vision problem, retry the same
                    // backend once without vision before falling through.
                    if (visionThisTry && isVisionLoadError(throwable.message)) {
                        TinyLog.w(TAG, "Load with vision failed on $preference, retrying without vision")
                        visionThisTry = false
                        continue
                    }
                    lastFailure = InferenceError.LoadFailed(throwable.message, throwable)
                    val msg = "Load failed on $preference for $modelId " +
                        "(${modelFile.name}, ${modelFile.length()} bytes, format=${format.displayName}): " +
                        "${throwable.javaClass.simpleName}: ${throwable.message}"
                    android.util.Log.e("GGUF_LOAD", msg, throwable)
                    TinyLog.e(TAG, msg, throwable)
                    break
                }
            }
        }

        val finalError = lastFailure ?: InferenceError.BackendUnavailable()
        _engineState.value = EngineState.Error(modelId, finalError)
        onProgress?.invoke(0f, ModelLoadStage.INITIALIZING)
        AppResult.Error(finalError.asAppError())
    }

    /** A blocking backend can allocate a handle before reporting cancellation or failure. */
    private suspend fun closeUninstalledRuntime(target: ModelRuntime) = withContext(NonCancellable) {
        try {
            withContext(dispatchers.io) { target.close() }
        } catch (exception: Exception) {
            // Do not mask the load error. Image admission also checks for a live uninstalled runtime.
            TinyLog.w(TAG, "Could not close the uninstalled ${target.format} runtime")
        }
    }

    /**
     * Build a fresh [ChatSession] on the live runtime, restoring prior history
     * and applying [SessionRequest.sampler].
     *
     * Native work — callers invoke this off the main thread. The load mutex is
     * held only during creation so a concurrent [unloadModel] can never pull
     * the runtime out from under a new session.
     *
     * @throws InferenceException when no model is loaded.
     */
    suspend fun createSession(request: SessionRequest, owner: Any? = null): ChatSession = mutex.withLock {
        if (imageOwner != null) throw InferenceException(InferenceError.NoModelLoaded)
        val current = runtime ?: throw InferenceException(InferenceError.NoModelLoaded)
        val server = appServerOwner ?: return@withLock current.createSession(request)
        if (owner == null || !hasServerPermit(server)) {
            throw InferenceException(InferenceError.NoModelLoaded)
        }
        borrowedRooms.add(owner)
        val file = activeConfig?.modelPath?.let(::File) ?: throw InferenceException(InferenceError.NoModelLoaded)
        // Read the exact backend's fixed prompt costs without retaining a native conversation.
        val probe = current.createSession(request.copy(history = emptyList(), pendingInputTokens = 0))
        val budget = try {
            probe.inputBudget ?: SessionInputBudget(request.maxContextTokens)
        } finally {
            probe.close()
        }
        SharedModelChatSession(request, budget) { turn, use ->
            if (!hasServerPermit(server)) throw InferenceException(InferenceError.NoModelLoaded)
            withOwnedSession(turn, file, server, use, requiredChatOwner = owner)
        }
    }

    /**
     * Keep the loaded model alive while a chat summary creates and drains
     * scratch native conversations. The ViewModel separately guards its
     * session from chat sends and closes.
     */
    internal suspend fun summarizeChatSession(
        expectedModelId: String,
        session: ChatSession,
        older: List<ChatTurn>
    ): String? = mutex.withLock {
        if (imageOwner != null || appServerOwner != null || residentModelId != expectedModelId ||
            _engineState.value !is EngineState.Ready || runtime?.isInitialized != true
        ) return@withLock null
        session.summarizeOlderTurns(older)
    }

    /**
     * Run [block] with a session whose runtime cannot be unloaded in the
     * meantime (the load mutex is held for the whole block). The session is
     * always closed afterwards. Used by [BenchmarkRunner], which measures a
     * full generation and must not race an engine swap.
     */
    suspend fun <T> withSession(request: SessionRequest, block: suspend (ChatSession) -> T): T =
        withSession(request, expectedModelFile = null, block = block)

    suspend fun <T> withSession(
        request: SessionRequest,
        expectedModelFile: File?,
        block: suspend (ChatSession) -> T
    ): T {
        val permit = currentCoroutineContext()[ServerLocalPermit]
        // Only a local turn admitted by this server can borrow its model for a game.
        if (permit != null && (!permit.valid || expectedModelFile == null)) {
            throw InferenceException(InferenceError.NoModelLoaded)
        }
        val owner = permit?.owner
        return withOwnedSession(request, expectedModelFile, owner, block)
    }

    private suspend fun hasServerPermit(owner: Any): Boolean =
        currentCoroutineContext()[ServerLocalPermit]?.let { it.valid && it.owner === owner } == true

    internal suspend fun dropServerWeights(owner: Any): Unit = mutex.withLock {
        if (appServerOwner === owner) unloadLocked()
    }

    internal suspend fun <T> withAppServerSession(
        request: SessionRequest,
        expectedModelFile: File,
        owner: Any,
        block: suspend (ChatSession) -> T,
    ): T = withOwnedSession(request, expectedModelFile, owner, block)

    private suspend fun <T> withOwnedSession(
        request: SessionRequest,
        expectedModelFile: File?,
        appServerOwner: Any?,
        block: suspend (ChatSession) -> T,
        requiredChatOwner: Any? = null,
    ): T =
        mutex.withLock {
            if (imageOwner != null || this.appServerOwner !== appServerOwner ||
                (requiredChatOwner != null && (requiredChatOwner !in borrowedRooms ||
                    appServerOwner == null || !hasServerPermit(appServerOwner)))
            ) {
                throw InferenceException(InferenceError.NoModelLoaded)
            }
            val current = runtime ?: throw InferenceException(InferenceError.NoModelLoaded)
            if (expectedModelFile != null && !hasLoadedFileLocked(expectedModelFile)) {
                throw InferenceException(InferenceError.NoModelLoaded)
            }
            val session = current.createSession(request)
            try {
                block(session)
            } finally {
                session.close()
            }
        }

    suspend fun hasLoadedFile(file: File): Boolean = mutex.withLock { hasLoadedFileLocked(file) }

    private fun hasLoadedFileLocked(file: File): Boolean =
        _engineState.value is EngineState.Ready && runtime?.isInitialized == true &&
            activeConfig?.modelPath == file.absolutePath

    /** Refuse active sessions and native reservations; keep the file off limits until cleanup ends. */
    internal suspend fun withStorageAccess(modelId: String?, delete: suspend () -> Unit): Boolean =
        withGuardedStorageAccess({ modelId == null || residentModelId == modelId }, delete)

    internal suspend fun withStorageFileAccess(file: File, delete: suspend () -> Unit): Boolean =
        withGuardedStorageAccess({
            val loaded = activeConfig?.modelPath?.let(::File)
            loaded != null && (loaded.canonicalFile == file.canonicalFile ||
                (loaded.parentFile?.canonicalFile == file.parentFile?.canonicalFile &&
                    file.name.isVisionProjectorFile()))
        }, delete)

    private suspend fun withGuardedStorageAccess(
        mayTouchLoadedFiles: () -> Boolean,
        delete: suspend () -> Unit,
    ): Boolean {
        if (!mutex.tryLock()) return false
        try {
            if (imageOwner != null || appServerOwner != null || nativeClosePendingLocked() ||
                hasRetainedBenchmarkWork()
            ) return false
            if (mayTouchLoadedFiles() && !unloadLocked()) return false
            delete()
            return true
        } finally {
            mutex.unlock()
        }
    }

    /** Free the live runtime and its native memory. Safe when nothing is loaded. */
    suspend fun unloadModel() {
        mutex.withLock {
            if (imageOwner != null || appServerOwner != null) return@withLock
            unloadLocked()
        }
    }

    /**
     * Unload the model on the singleton [scope] that outlives any ViewModel.
     * Use this from [ViewModel.onCleared] where [viewModelScope] is already
     * cancelled and a regular `launch` would be a no-op.
     */
    fun unloadInBackground(owner: Any) {
        scope.launch {
            mutex.withLock {
                borrowedRooms.remove(owner)
                if (chatOwner !== owner) return@withLock
                // A server or game may still need the model after the room closes.
                if (appServerOwner != null || hasRetainedTextWork()) chatOwner = null else unloadLocked()
            }
        }
    }

    private suspend fun unloadLocked(): Boolean = withContext(NonCancellable) {
        withContext(dispatchers.io) { runtime?.close() }
        clearRuntimeLocked()
        val released = !nativeClosePendingLocked()
        TinyLog.i(TAG, if (released) "Model unloaded" else "Model detached; waiting for native close")
        released
    }

    private fun clearRuntimeLocked() {
        runtime = null
        activeConfig = null
        residentModelId = null
        chatOwner = null
        _engineState.value = EngineState.Idle
    }

    /**
     * Rebuild the live runtime WITHOUT its vision path, keeping the same
     * model file + backend + token budget. Self-healing path for
     * `TF_LITE_VISION_ENCODER not found`: a handle that was built with vision
     * against a text-only model can never create a conversation, so drop
     * vision and retry instead of leaving the chat unusable.
     *
     * @return true when the runtime was rebuilt without vision.
     */
    suspend fun reloadWithoutVision(): Boolean = mutex.withLock {
        if (imageOwner != null || appServerOwner != null) return false
        val current = runtime ?: return false
        val config = activeConfig ?: return false
        if (!config.visionEnabled) return false
        val modelId = (engineState.value as? EngineState.Ready)?.model?.modelId ?: return false
        val reloaded = current.reloadWithoutVision()
        if (reloaded) {
            activeConfig = config.copy(visionEnabled = false)
            _engineState.value = EngineState.Ready(
                LoadedModel(modelId, config.backend, config.maxNumTokens, false)
            )
            TinyLog.i(TAG, "Reloaded $modelId without vision")
        }
        reloaded
    }

    private fun isVisionLoadError(message: String?): Boolean =
        message != null && (
            message.contains("TF_LITE_VISION_ENCODER") ||
                message.contains("vision encoder", ignoreCase = true) ||
                message.contains("vision executor", ignoreCase = true)
            )

    /** Called by the app's ComponentCallbacks2 under memory pressure. */
    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE && runtime != null) {
            TinyLog.w(TAG, "onTrimMemory($level): unloading model to relieve pressure")
            scope.launch { unloadModel() }
        }
    }

    /**
     * Collapse the typed inference error into a user-presentable AppError.
     * The copy here is what the chat UI renders when the friendly engine-state
     * banner is not enough, so it must be localized — not the raw native text.
     */
    private fun InferenceError.asAppError(): AppError {
        val localized: String = when (this) {
            is InferenceError.OutOfMemory -> context.getString(R.string.chat_error_out_of_memory)
            is InferenceError.ModelFileMissing -> context.getString(R.string.chat_error_model_file_missing_short)
            is InferenceError.BackendUnavailable -> context.getString(R.string.chat_error_no_backend)
            is InferenceError.LoadFailed -> context.getString(R.string.chat_error_failed_to_load)
            is InferenceError.GenerationFailed -> context.getString(R.string.chat_error_generation_failed)
            is InferenceError.UnsupportedFormat ->
                context.getString(R.string.chat_error_unsupported_format, format)
            InferenceError.NoModelLoaded -> context.getString(R.string.chat_error_no_model_loaded)
        }
        return AppError.Unknown(localized)
    }
}

internal enum class ImageRuntimeAccess { AVAILABLE, CACHED_TEXT_MODEL, CHAT, SERVER, BUSY }

/** Thrown when an operation requires a loaded model but none is present. */
class InferenceException(val inferenceError: InferenceError) : Exception(inferenceError.message)
