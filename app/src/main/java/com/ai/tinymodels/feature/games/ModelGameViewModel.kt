package com.ai.tinymodels.feature.games

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.ads.FullScreenAdSession
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameServerBusy
import com.ai.tinymodels.domain.games.GameTurnProgress
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameSessionStore
import com.ai.tinymodels.domain.games.NoGameModel
import com.ai.tinymodels.domain.games.StoredGame
import com.ai.tinymodels.domain.games.XoModelLoadFailed
import com.ai.tinymodels.domain.games.XoModelMissing
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFilePolicy
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.feature.chat.model.ModelLoadProgress
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class GameWork { LOADING_GAME, PREPARING, LOADING_MODEL, SAVING, THINKING }

internal enum class GameError { HISTORY, SAVE, SERVER_BUSY, MISSING_MODEL, MODEL_LOAD, MODEL_REPLY, INVALID_MOVE, NO_PAPERS }

/** Screen state shared by every model-backed game; [game] is the decoded game state. */
internal data class GameUi<G>(
    val files: List<DownloadedModelFile>? = null,
    val filesFailed: Boolean = false,
    val stored: StoredGame? = null,
    val game: G? = null,
    val work: GameWork? = null,
    val modelProgress: ModelLoadProgress? = null,
    val modelReady: Boolean = false,
    val queued: Boolean = false,
    val error: GameError? = null,
    /** Free text from the model, such as a position analysis. */
    val note: String? = null,
    /** The model's own one-line reason for its last move. */
    val modelSays: String? = null,
    /** The earned best move for this turn. */
    val bestMove: Int? = null
) {
    val busy: Boolean get() = work != null
    val canUseBackup: Boolean get() = work == null && (error == GameError.INVALID_MOVE || error == GameError.MODEL_REPLY)
}

/**
 * Loads the opponent model, saves every change before the next step, and reopens saved games.
 * Subclasses call [initialize] at the end of their own init so their fields exist first.
 */
internal abstract class ModelGameViewModel<G : Any>(
    private val savedState: SavedStateHandle,
    protected val store: GameSessionStore,
    private val models: ModelRepository,
    protected val opponent: XoOpponent,
    private val kind: GameKind
) : ViewModel() {
    protected val mutableState = MutableStateFlow(GameUi<G>())
    val state: StateFlow<GameUi<G>> = mutableState.asStateFlow()
    private var action: Job? = null
    private var fileObserver: Job? = null
    private val requestedId: String?
        get() = savedState.get<String>(ACTIVE_ID) ?: savedState.get<String>("gameId")?.takeUnless { it == "new" }

    protected abstract fun decode(stored: StoredGame): G
    protected abstract fun encode(game: G): String
    protected abstract fun outcome(game: G): GameOutcome

    /** Runs after a new or saved game is on screen with its model loaded, such as the model's opening move. */
    protected open suspend fun afterOpen(game: G) = Unit

    /** A game that exists by its id alone, such as the word of the day, the first time it is opened. */
    protected open fun createRequested(id: String): StoredGame? = null

    /** The model of a game being created, before it has been saved. */
    private var startingModel: GameModelFile? = null
    protected val model: GameModelFile? get() = mutableState.value.stored?.model ?: startingModel

    protected fun initialize() {
        refreshFiles()
        if (requestedId != null) reopen()
    }

    fun refreshFiles() {
        fileObserver?.cancel()
        mutableState.update { it.copy(filesFailed = false) }
        fileObserver = viewModelScope.launch {
            try {
                models.observeDownloadedFiles().collect { files ->
                    val playable = files.filter { ModelFilePolicy.isRunnable(it.fileName) && !it.fileName.isVisionProjectorFile() }
                    mutableState.update { it.copy(files = playable) }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                mutableState.update { it.copy(filesFailed = true) }
            }
        }
    }

    /** Creates and saves a new game, loading [model] first unless the game is played without one. */
    protected fun startGame(model: GameModelFile, side: String, create: suspend () -> G?) {
        if (mutableState.value.game != null && mutableState.value.stored != null &&
            outcome(mutableState.value.game!!) == GameOutcome.IN_PROGRESS) return
        val withModel = model != NoGameModel
        launchWork(if (withModel) GameWork.LOADING_MODEL else GameWork.PREPARING,
            if (withModel) GameError.MODEL_LOAD else GameError.SAVE) {
            if (withModel) prepare(model)
            mutableState.update { it.copy(stored = null, game = null) }
            startingModel = model
            val game = try {
                create()
            } finally {
                startingModel = null
            } ?: return@launchWork
            mutableState.update { it.copy(work = GameWork.SAVING) }
            val now = System.currentTimeMillis()
            val stored = StoredGame(UUID.randomUUID().toString(), kind, model, side, encode(game), now, now)
            try {
                store.create(stored)
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                showError(GameError.SAVE)
                return@launchWork
            }
            savedState[ACTIVE_ID] = stored.id
            mutableState.update { it.copy(stored = stored, game = game, note = null) }
            afterOpen(game)
        }
    }

    fun reopen() {
        val id = requestedId ?: return
        launchWork(GameWork.LOADING_GAME, GameError.HISTORY) {
            val stored = store.find(kind, id) ?: createRequested(id)?.also { store.create(it) }
            val game = stored?.let { runCatching { decode(it) }.getOrNull() }
            if (stored == null || game == null) {
                showError(GameError.HISTORY)
                return@launchWork
            }
            mutableState.update { it.copy(stored = stored, game = game) }
            if (outcome(game) == GameOutcome.IN_PROGRESS) {
                if (stored.model == NoGameModel) mutableState.update { it.copy(modelReady = true) }
                else if (!loadModel(stored.model)) return@launchWork
                afterOpen(game)
            }
        }
    }

    /** Loads the game's model again after a failure, then continues where the game stopped. */
    fun retryModel() {
        val stored = mutableState.value.stored ?: return
        val game = mutableState.value.game ?: return
        if (stored.model == NoGameModel) return
        launchWork(GameWork.LOADING_MODEL, GameError.MODEL_LOAD) {
            if (loadModel(stored.model)) afterOpen(game)
        }
    }

    fun stopThinking() {
        if (mutableState.value.queued || mutableState.value.work == GameWork.THINKING) action?.cancel()
    }

    fun dismissError() = mutableState.update { it.copy(error = null) }

    /** Saves [next] and shows it; on a conflict the stored game is reloaded and false is returned. */
    protected suspend fun save(next: G): Boolean {
        val snapshot = mutableState.value
        val stored = snapshot.stored ?: return false
        val previous = snapshot.game ?: return false
        val now = System.currentTimeMillis()
        val position = encode(next)
        try {
            if (store.update(stored, position, now)) {
                if (outcome(next) != GameOutcome.IN_PROGRESS && outcome(previous) == GameOutcome.IN_PROGRESS) {
                    FullScreenAdSession.recordFinished(stored.id)
                }
                mutableState.update { it.copy(stored = stored.copy(position = position, updatedAt = now), game = next) }
                return true
            }
            store.find(kind, stored.id)?.let { fresh ->
                mutableState.update { it.copy(stored = fresh, game = runCatching { decode(fresh) }.getOrNull() ?: it.game) }
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            // The previous state stays on screen so the player can retry.
        }
        showError(GameError.SAVE)
        return false
    }

    /** Free text from the game's model, or an empty string when it timed out or failed. */
    protected suspend fun generate(prompt: String, maxChars: Int = 420): String {
        val model = model?.takeUnless { it == NoGameModel } ?: return ""
        return try {
            opponent.generate(model, prompt, maxChars)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: GameServerBusy) {
            throw failure
        } catch (failure: XoModelMissing) {
            throw failure
        } catch (failure: XoModelLoadFailed) {
            throw failure
        } catch (_: Exception) {
            ""
        }
    }

    protected fun showError(error: GameError) {
        mutableState.update {
            it.copy(error = error, modelReady = it.modelReady && error != GameError.MISSING_MODEL && error != GameError.MODEL_LOAD)
        }
    }

    protected fun launchWork(work: GameWork, fallback: GameError, clearNote: Boolean = false, block: suspend () -> Unit) {
        if (mutableState.value.work != null) return
        mutableState.update { it.copy(work = work, error = null, note = if (clearNote) null else it.note) }
        action = viewModelScope.launch(GameTurnProgress { queued -> mutableState.update { it.copy(queued = queued) } }) {
            try {
                block()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: GameServerBusy) {
                showError(GameError.SERVER_BUSY)
            } catch (_: XoModelMissing) {
                showError(GameError.MISSING_MODEL)
            } catch (_: XoModelLoadFailed) {
                showError(GameError.MODEL_LOAD)
            } catch (_: Exception) {
                showError(fallback)
            } finally {
                mutableState.update { it.copy(work = null, queued = false, modelProgress = null) }
            }
        }
    }

    protected fun setWork(work: GameWork) = mutableState.update { it.copy(work = work) }

    private suspend fun loadModel(model: GameModelFile): Boolean {
        setWork(GameWork.LOADING_MODEL)
        return try {
            prepare(model)
            true
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: XoModelMissing) {
            showError(GameError.MISSING_MODEL)
            false
        } catch (_: Exception) {
            showError(GameError.MODEL_LOAD)
            false
        }
    }

    private suspend fun prepare(model: GameModelFile) {
        progress(model, 0f)
        mutableState.update { it.copy(modelReady = false) }
        try {
            viewModelScope.coroutineContext[Job]?.let { opponent.retainModelFor(it) }
            opponent.load(model) { progress(model, it) }
            mutableState.update { it.copy(modelReady = true) }
        } finally {
            mutableState.update { it.copy(modelProgress = null) }
        }
    }

    private fun progress(model: GameModelFile, value: Float) {
        val stage = when {
            value >= 1f -> ModelLoadProgress.LoadStage.READY
            value >= .5f -> ModelLoadProgress.LoadStage.LOADING_WEIGHTS
            else -> ModelLoadProgress.LoadStage.INITIALIZING
        }
        mutableState.update { it.copy(modelProgress = ModelLoadProgress(model.modelId, value, stage, model.fileName)) }
    }

    private companion object {
        const val ACTIVE_ID = "activeGameId"
    }
}
