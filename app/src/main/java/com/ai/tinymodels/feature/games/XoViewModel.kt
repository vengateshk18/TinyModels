package com.ai.tinymodels.feature.games

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.ads.FullScreenAdSession
import com.ai.tinymodels.domain.games.ChooseXoMove
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameServerBusy
import com.ai.tinymodels.domain.games.GameTurnProgress
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoEngine
import com.ai.tinymodels.domain.games.XoGame
import com.ai.tinymodels.domain.games.XoGameRepository
import com.ai.tinymodels.domain.games.XoMark
import com.ai.tinymodels.domain.games.XoModelLoadFailed
import com.ai.tinymodels.domain.games.XoModelMissing
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.games.XoPrompt
import com.ai.tinymodels.domain.games.XoResult
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.ModelFilePolicy
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.feature.chat.model.ModelLoadProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

internal enum class XoSide { X, O, RANDOM }
internal enum class XoWork { LOADING_GAME, LOADING_MODEL, SAVING, MODEL_TURN, ANALYZING }
internal enum class XoError { HISTORY, SAVE, SERVER_BUSY, MISSING_MODEL, MODEL_LOAD, MODEL_MOVE, INVALID_MOVE, ANALYSIS }

internal data class XoState(
    val files: List<DownloadedModelFile>? = null,
    val filesFailed: Boolean = false,
    val game: XoGame? = null,
    val work: XoWork? = null,
    val modelProgress: ModelLoadProgress? = null,
    val modelReady: Boolean = false,
    val queued: Boolean = false,
    val error: XoError? = null,
    val analysis: String? = null,
    /** The model's own one-line reason for its last move. */
    val modelSays: String? = null,
    /** The earned best cell for this turn. */
    val bestMove: Int? = null
) {
    val canUseBackup: Boolean
        get() = work == null && (error == XoError.INVALID_MOVE || error == XoError.MODEL_MOVE)
}

@HiltViewModel
internal class XoViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val repository: XoGameRepository,
    private val models: ModelRepository,
    private val opponent: XoOpponent,
    private val chooseMove: ChooseXoMove
) : ViewModel() {
    private val _state = MutableStateFlow(XoState())
    val state = _state.asStateFlow()
    private val requestedGameId: String? get() =
        savedState.get<String>("activeGameId") ?: savedState.get<String>("gameId")?.takeUnless { it == "new" }
    private var action: Job? = null
    private var fileObserver: Job? = null

    init {
        refreshFiles()
        if (requestedGameId != null) reopen()
    }

    fun refreshFiles() {
        fileObserver?.cancel()
        _state.update { it.copy(filesFailed = false) }
        fileObserver = viewModelScope.launch {
            try {
                models.observeDownloadedFiles().collect { files ->
                    val playable = files.filter { file ->
                        ModelFilePolicy.isRunnable(file.fileName) && !file.fileName.isVisionProjectorFile()
                    }
                    _state.update { it.copy(files = playable) }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                _state.update { it.copy(filesFailed = true) }
            }
        }
    }

    fun start(side: XoSide, model: GameModelFile, level: GameLevel = GameLevel.DEFAULT) {
        if (_state.value.game != null) return
        launchWork(XoWork.LOADING_MODEL, XoError.MODEL_LOAD) {
            prepare(model)
            _state.update { it.copy(work = XoWork.SAVING) }
            val now = System.currentTimeMillis()
            val mark = when (side) {
                XoSide.X -> XoMark.X
                XoSide.O -> XoMark.O
                XoSide.RANDOM -> if (Random.nextBoolean()) XoMark.X else XoMark.O
            }
            val game = XoGame(UUID.randomUUID().toString(), model, XoBoard.start(mark), now, now, level)
            try {
                repository.create(game)
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                showError(XoError.SAVE)
                return@launchWork
            }
            savedState["activeGameId"] = game.id
            _state.update { it.copy(game = game) }
        }
    }

    fun reopen() {
        val id = requestedGameId ?: return
        launchWork(XoWork.LOADING_GAME, XoError.HISTORY) {
            val game = repository.find(id)
            if (game == null) {
                showError(XoError.HISTORY)
                return@launchWork
            }
            _state.update { it.copy(game = game) }
            if (game.board.result == XoResult.IN_PROGRESS) {
                runTurnAfterLoading(game)
            }
        }
    }

    fun humanMove(cell: Int) {
        val snapshot = _state.value
        val game = snapshot.game ?: return
        if (!snapshot.modelReady) return
        val next = game.board.play(cell, human = true) ?: return
        _state.update { it.copy(modelSays = null, bestMove = null) }
        launchWork(XoWork.SAVING, XoError.SAVE, clearAnalysis = true) {
            val saved = saveMove(game, next) ?: return@launchWork
            if (saved.board.result == XoResult.IN_PROGRESS) modelTurn(saved)
        }
    }

    fun askAgain() {
        val game = _state.value.game ?: return
        if (game.board.result != XoResult.IN_PROGRESS) return
        launchWork(XoWork.LOADING_MODEL, XoError.MODEL_LOAD) { runTurnAfterLoading(game) }
    }

    fun useBackupMove() {
        val snapshot = _state.value
        val game = snapshot.game ?: return
        if (!snapshot.canUseBackup) return
        val cell = game.board.rankedModelMoves().firstOrNull() ?: return
        val board = game.board.play(cell, human = false) ?: return
        launchWork(XoWork.SAVING, XoError.SAVE) { saveMove(game, board) }
    }

    /** The model's own words about the position. Part of an earned hint, never free. */
    fun analyze() {
        val snapshot = _state.value
        if (snapshot.bestMove == null) return
        val game = snapshot.game ?: return
        if (!snapshot.modelReady || !game.board.humanTurn || game.board.result != XoResult.IN_PROGRESS) return
        launchWork(XoWork.ANALYZING, XoError.ANALYSIS, clearAnalysis = true) {
            val text = opponent.respond(game.model, XoPrompt.analysis(game.board), analysis = true)
            if (text.isBlank()) showError(XoError.ANALYSIS)
            else _state.update { it.copy(analysis = text) }
        }
    }

    fun showBestMove() {
        val board = _state.value.game?.board ?: return
        if (!board.humanTurn) return
        _state.update { it.copy(bestMove = XoEngine.rate(board).firstOrNull()?.move) }
    }

    fun stopThinking() {
        val work = _state.value.work
        if (_state.value.queued || work == XoWork.MODEL_TURN || work == XoWork.ANALYZING) action?.cancel()
    }

    private suspend fun runTurnAfterLoading(game: XoGame) {
        _state.update { it.copy(work = XoWork.LOADING_MODEL, modelReady = false) }
        try {
            prepare(game.model)
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: GameServerBusy) {
            showError(XoError.SERVER_BUSY)
            return
        } catch (_: XoModelMissing) {
            showError(XoError.MISSING_MODEL)
            return
        } catch (_: Exception) {
            showError(XoError.MODEL_LOAD)
            return
        }
        if (!game.board.humanTurn) modelTurn(game)
    }

    private suspend fun prepare(model: GameModelFile) {
        updateProgress(model, 0f)
        try {
            viewModelScope.coroutineContext[Job]?.let { opponent.retainModelFor(it) }
            opponent.load(model) { updateProgress(model, it) }
            _state.update { it.copy(modelReady = true) }
        } finally {
            _state.update { it.copy(modelProgress = null) }
        }
    }

    private fun updateProgress(model: GameModelFile, progress: Float) {
        val stage = when {
            progress >= 1f -> ModelLoadProgress.LoadStage.READY
            progress >= 0.5f -> ModelLoadProgress.LoadStage.LOADING_WEIGHTS
            else -> ModelLoadProgress.LoadStage.INITIALIZING
        }
        _state.update { it.copy(modelProgress = ModelLoadProgress(model.modelId, progress, stage, model.fileName)) }
    }

    private suspend fun modelTurn(game: XoGame) {
        _state.update { it.copy(work = XoWork.MODEL_TURN) }
        val move = try {
            chooseMove(game)
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: GameServerBusy) {
            showError(XoError.SERVER_BUSY)
            return
        } catch (_: XoModelMissing) {
            showError(XoError.MISSING_MODEL)
            return
        } catch (_: XoModelLoadFailed) {
            showError(XoError.MODEL_LOAD)
            return
        } catch (_: Exception) {
            showError(XoError.MODEL_MOVE)
            return
        }
        val next = move?.let { game.board.play(it.move, human = false) }
        if (next == null) {
            showError(XoError.INVALID_MOVE)
            return
        }
        _state.update { it.copy(work = XoWork.SAVING) }
        if (saveMove(game, next) != null) _state.update { it.copy(modelSays = move.why) }
    }

    private suspend fun saveMove(game: XoGame, board: XoBoard): XoGame? {
        val now = System.currentTimeMillis()
        try {
            if (repository.saveMove(game, board, now)) {
                if (game.board.result == XoResult.IN_PROGRESS && board.result != XoResult.IN_PROGRESS) {
                    FullScreenAdSession.recordFinished(game.id)
                }
                return game.copy(board = board, updatedAt = now).also { changed ->
                    _state.update { it.copy(game = changed) }
                }
            }
            val current = repository.find(game.id)
            _state.update { it.copy(game = current) }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            // Keep the previous board visible so the player can retry.
        }
        showError(XoError.SAVE)
        return null
    }

    private fun showError(error: XoError) {
        _state.update {
            it.copy(error = error, modelReady = it.modelReady &&
                error != XoError.MISSING_MODEL && error != XoError.MODEL_LOAD)
        }
    }

    private fun launchWork(
        work: XoWork,
        fallback: XoError,
        clearAnalysis: Boolean = false,
        block: suspend () -> Unit
    ) {
        if (_state.value.work != null) return
        _state.update { it.copy(work = work, error = null, analysis = if (clearAnalysis) null else it.analysis) }
        action = viewModelScope.launch(GameTurnProgress { queued -> _state.update { it.copy(queued = queued) } }) {
            try {
                block()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: XoModelMissing) {
                showError(XoError.MISSING_MODEL)
            } catch (_: XoModelLoadFailed) {
                showError(XoError.MODEL_LOAD)
            } catch (_: GameServerBusy) {
                showError(XoError.SERVER_BUSY)
            } catch (_: Exception) {
                showError(fallback)
            } finally {
                _state.update { it.copy(work = null, queued = false, modelProgress = null) }
            }
        }
    }
}
