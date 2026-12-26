package com.ai.tinymodels.feature.games

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.addons.AddOnStore
import com.ai.tinymodels.data.games.ChessOpponent
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameOutcomes
import com.ai.tinymodels.domain.games.GameSessionStore
import com.ai.tinymodels.domain.games.GameSide
import com.ai.tinymodels.domain.games.StoredGame
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.ChessMove
import com.ai.tinymodels.domain.games.chess.ChessResult
import com.ai.tinymodels.domain.games.chess.ChooseChessMove
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.domain.games.chess.outcome
import com.ai.tinymodels.domain.repository.ModelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the chess board shows besides the game itself. */
internal data class ChessBoardUi(
    /** From and to of a pawn that waits for its new piece. */
    val promoting: Pair<Int, Int>? = null,
    /** The player's chance to win as the model sees it, from 0 to 1. */
    val winChance: Float? = null,
    val hint: ChessMove? = null
)

@HiltViewModel
internal class ChessViewModel(
    savedState: SavedStateHandle,
    store: GameSessionStore,
    models: ModelRepository,
    opponent: XoOpponent,
    private val chooseMove: ChooseChessMove,
    private val addOns: AddOnStore
) : ModelGameViewModel<ChessGame>(savedState, store, models, opponent, GameKind.CHESS) {
    @Inject constructor(
        savedState: SavedStateHandle, store: GameSessionStore, models: ModelRepository, opponent: ChessOpponent, chooseMove: ChooseChessMove, addOns: AddOnStore
    ) : this(savedState, store, models, opponent as XoOpponent, chooseMove, addOns)

    private val mutableBoard = MutableStateFlow(ChessBoardUi())
    val board: StateFlow<ChessBoardUi> = mutableBoard.asStateFlow()

    /** The download of the chess model. Null until it is known. */
    val download: StateFlow<AddOnState?> = addOns.observe(AddOn.CHESS).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init { initialize() }

    fun downloadModel() { viewModelScope.launch { addOns.download(AddOn.CHESS) } }
    fun discardDownload() { viewModelScope.launch { addOns.discard(AddOn.CHESS) } }
    fun cancelDownload() = addOns.cancel(AddOn.CHESS)

    override fun decode(stored: StoredGame) = ChessGame.restore(GameSide.decode(stored.side).first == GameOutcomes.WHITE, stored.position)
    override fun encode(game: ChessGame) = game.encode()
    override fun outcome(game: ChessGame) = game.outcome

    override suspend fun afterOpen(game: ChessGame) {
        if (!game.humanTurn && game.result == ChessResult.IN_PROGRESS) modelTurn(game)
    }

    fun start(model: GameModelFile, playWhite: Boolean, level: GameLevel) {
        mutableBoard.value = ChessBoardUi()
        startGame(model, GameSide.encode(if (playWhite) GameOutcomes.WHITE else GameOutcomes.BLACK, level)) { ChessGame.start(playWhite) }
    }

    /** Moves a piece of the player. A pawn that reaches the end first asks what it should become. */
    fun move(from: Int, to: Int) {
        val game = playable() ?: return
        val moves = game.position.legalMoves().filter { it.from == from && it.to == to }
        when {
            moves.isEmpty() -> Unit
            moves.first().promotion != null -> mutableBoard.update { it.copy(promoting = from to to) }
            else -> play(game, moves.single())
        }
    }

    fun promote(kind: PieceKind?) {
        val (from, to) = board.value.promoting ?: return
        mutableBoard.update { it.copy(promoting = null) }
        if (kind != null) play(playable() ?: return, ChessMove(from, to, kind))
    }

    private fun playable(): ChessGame? =
        state.value.takeIf { it.modelReady && it.work == null }?.game?.takeIf { it.humanTurn && it.result == ChessResult.IN_PROGRESS }

    private fun play(game: ChessGame, move: ChessMove) {
        val next = game.play(move) ?: return
        mutableBoard.update { it.copy(hint = null) }
        mutableState.update { it.copy(modelSays = null) }
        launchWork(GameWork.SAVING, GameError.SAVE) {
            if (save(next) && next.result == ChessResult.IN_PROGRESS) modelTurn(next)
        }
    }

    fun askAgain() {
        val game = state.value.game ?: return
        if (game.humanTurn || game.result != ChessResult.IN_PROGRESS) return
        launchWork(GameWork.THINKING, GameError.MODEL_REPLY) { modelTurn(game) }
    }

    fun useBackupMove() {
        val game = state.value.game ?: return
        if (!state.value.canUseBackup) return
        launchWork(GameWork.THINKING, GameError.SAVE) { chooseMove.best(game)?.let(game::play)?.let { save(it) } }
    }

    /** Removes the player's last move and the answer to it. */
    fun takeBack() {
        val back = state.value.game?.takeIf { it.result == ChessResult.IN_PROGRESS }?.takeBack() ?: return
        mutableBoard.value = ChessBoardUi()
        launchWork(GameWork.SAVING, GameError.SAVE) { save(back) }
    }

    fun resign() {
        val game = state.value.game?.takeIf { it.result == ChessResult.IN_PROGRESS } ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(game.resign()) }
    }

    /** An earned extra: marks the best move. Not stoppable, so the reward always arrives. */
    fun showBestMove() {
        val game = playable() ?: return
        launchWork(GameWork.PREPARING, GameError.MODEL_REPLY) {
            val best = chooseMove.best(game)
            mutableBoard.update { it.copy(hint = best) }
        }
    }

    private suspend fun modelTurn(game: ChessGame) {
        val model = model ?: return
        setWork(GameWork.THINKING)
        val level = state.value.stored?.side?.let { GameSide.decode(it).second } ?: GameLevel.DEFAULT
        val reply = chooseMove(model, game, level)
        val next = reply?.let { game.play(it.move) }
        if (next == null) {
            showError(GameError.INVALID_MOVE)
            return
        }
        setWork(GameWork.SAVING)
        if (save(next)) {
            mutableBoard.update { it.copy(winChance = 1 - reply.winChance) }
            mutableState.update { it.copy(modelSays = reply.says) }
        }
    }
}

/** Tiny plays the model: it acts out what happens on the board, and is a kind winner. */
internal fun chessMood(game: ChessGame, work: GameWork?): TinyMood {
    val tookSomething = game.lastMove?.let { game.positions[game.positions.size - 2].isCapture(it) } == true
    return when {
        game.result.isDraw -> TinyMood.HAPPY
        game.result != ChessResult.IN_PROGRESS -> if (game.humanWins) TinyMood.CHEER else TinyMood.LOVE
        work == GameWork.THINKING -> TinyMood.THINKING
        tookSomething -> if (game.humanTurn) TinyMood.HAPPY else TinyMood.CONFUSED
        else -> TinyMood.CURIOUS
    }
}
