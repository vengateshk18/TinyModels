package com.ai.tinymodels.feature.daily

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.domain.daily.ChallengeProgress
import com.ai.tinymodels.domain.daily.ChessPuzzle
import com.ai.tinymodels.domain.daily.ChessPuzzleMove
import com.ai.tinymodels.domain.daily.ChessPuzzleRound
import com.ai.tinymodels.domain.daily.DailyChallengeSource
import com.ai.tinymodels.domain.daily.DailyChessSource
import com.ai.tinymodels.domain.daily.DailyClock
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameStats
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.ChessMove
import com.ai.tinymodels.domain.games.chess.PieceKind
import com.ai.tinymodels.feature.games.ChessBoardUi
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ChessPuzzleUi(
    val day: LocalDate? = null,
    val puzzle: ChessPuzzle? = null,
    val round: ChessPuzzleRound? = null,
    /** What is on screen: the round's game, or a move being shown before it is answered or taken back. */
    val game: ChessGame? = null,
    val animating: Boolean = false,
    val message: ChallengeMessage? = null,
    /** The hint, and a pawn that waits for its new piece. */
    val board: ChessBoardUi = ChessBoardUi(),
    val progress: ChallengeProgress = ChallengeProgress(),
    val streak: Int = 0
) {
    val solved: Boolean get() = day?.let(progress::solvedOn) == true
    val canPlay: Boolean get() = round != null && !animating && !solved
}

/** One checkmate puzzle a day. It runs without any AI model: the chess rules answer everything. */
@HiltViewModel
internal class DailyChessViewModel(
    private val source: DailyChessSource,
    private val challenge: DailyChallengeSource,
    records: GameRecordSource,
    private val clock: DailyClock,
    private val compute: CoroutineDispatcher
) : ViewModel() {
    @Inject constructor(source: DailyChessSource, challenge: DailyChallengeSource, records: GameRecordSource, clock: DailyClock) :
        this(source, challenge, records, clock, Dispatchers.Default)

    private val _state = MutableStateFlow(ChessPuzzleUi())
    val state = _state.asStateFlow()
    private var loading: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            combine(source.chessProgress, challenge.progress, records.observeRecords().catch { emit(emptyList()) }, ::Triple).collect { (mine, shared, played) ->
                val today = _state.value.day ?: clock.today()
                _state.update { it.copy(progress = mine.on(today), streak = GameStats.from(played, today, clock.zone, shared.activeDays).dayStreak) }
            }
        }
    }

    /** Loads today's puzzle, and the next one when the screen is still open after midnight. */
    fun refresh() {
        val today = clock.today()
        if (_state.value.day == today || loading?.isActive == true) return
        loading = viewModelScope.launch {
            val puzzle = source.chessPuzzle(today)
            val progress = source.chessProgress.first().on(today)
            val round = withContext(compute) { ChessPuzzleRound.start(puzzle).let { if (progress.solvedOn(today)) it.finished() else it } }
            _state.update { it.copy(day = today, puzzle = puzzle, round = round, game = round.game, progress = progress, message = null, board = ChessBoardUi(), animating = false) }
        }
    }

    fun move(from: Int, to: Int) {
        val round = _state.value.takeIf { it.canPlay }?.round ?: return
        val moves = round.game.position.legalMoves().filter { it.from == from && it.to == to }
        when {
            moves.isEmpty() -> Unit
            moves.first().promotion != null -> _state.update { it.copy(board = it.board.copy(promoting = from to to)) }
            else -> play(round, moves.single())
        }
    }

    fun promote(kind: PieceKind?) {
        val (from, to) = _state.value.board.promoting ?: return
        _state.update { it.copy(board = it.board.copy(promoting = null)) }
        val round = _state.value.takeIf { it.canPlay }?.round ?: return
        if (kind != null) play(round, ChessMove(from, to, kind))
    }

    private fun play(round: ChessPuzzleRound, move: ChessMove) {
        val day = _state.value.day ?: return
        _state.update { it.copy(animating = true, board = ChessBoardUi(), message = null) }
        viewModelScope.launch {
            when (val answer = withContext(compute) { round.play(move) }) {
                null -> _state.update { it.copy(animating = false) }
                is ChessPuzzleMove.Wrong -> {
                    _state.update { it.copy(game = answer.shown, message = ChallengeMessage.TRY_AGAIN) }
                    source.updateChess { it.missed(day) }
                    delay(WRONG_MS)
                    _state.update { it.copy(game = round.game, animating = false) }
                }
                is ChessPuzzleMove.Correct -> {
                    _state.update { it.copy(game = answer.shown, message = ChallengeMessage.GOOD_MOVE) }
                    if (answer.round.solved) {
                        source.updateChess { it.solved(day) }
                        // A solved chess puzzle keeps the games streak alive as well.
                        challenge.update { it.alsoPlayed(day) }
                    } else delay(REPLY_MS)
                    _state.update { it.copy(round = answer.round, game = answer.round.game, animating = false) }
                }
            }
        }
    }

    /** An earned extra: marks a move that keeps the mate. */
    fun hint() {
        val snapshot = _state.value
        val day = snapshot.day ?: return
        val round = snapshot.round?.takeIf { snapshot.canPlay && snapshot.board.hint == null } ?: return
        viewModelScope.launch {
            val move = withContext(compute) { round.hint() } ?: return@launch
            source.updateChess { it.hinted(day) }
            _state.update { if (it.round == round) it.copy(board = it.board.copy(hint = move)) else it }
        }
    }

    /** The mate itself, for a day that was already solved. */
    private fun ChessPuzzleRound.finished(): ChessPuzzleRound {
        var round = this
        while (true) round = (round.play(round.hint() ?: return round) as? ChessPuzzleMove.Correct ?: return round).round
    }

    private companion object {
        const val WRONG_MS = 1_250L
        const val REPLY_MS = 700L
    }
}
