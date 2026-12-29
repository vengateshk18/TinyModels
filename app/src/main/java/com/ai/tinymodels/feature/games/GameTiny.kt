package com.ai.tinymodels.feature.games

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ai.tinymodels.core.ui.tiny.TINY_SINK
import com.ai.tinymodels.core.ui.tiny.Tiny
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.core.ui.tiny.TinyStance
import com.ai.tinymodels.domain.games.C4Result
import com.ai.tinymodels.domain.games.ConnectFourBoard
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.PaperQuizGame
import com.ai.tinymodels.domain.games.RiddleGame
import com.ai.tinymodels.domain.games.RiddleRoundState
import com.ai.tinymodels.domain.games.TwentyAnswer
import com.ai.tinymodels.domain.games.TwentyQuestions
import com.ai.tinymodels.domain.games.WordGame
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoResult
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.outcome
import com.ai.tinymodels.feature.tiny.tinyMood
import kotlinx.coroutines.delay

/**
 * What Tiny does in a game right now. [moment] is a short reaction to what has just happened; it plays when [key]
 * changes, and then Tiny goes on with [rest]. While [waiting] for the player for long, Tiny dozes off.
 */
internal data class TinyScene(val rest: TinyMood, val moment: TinyMood? = null, val key: Any? = null, val waiting: Boolean = false)

private const val MOMENT_MS = 1_900L
private const val HELLO_MS = 2_200L
private const val DOZE_MS = 45_000L

/** In the board games Tiny plays the model: your threats worry it, and it is a kind winner. */
internal fun chessScene(game: ChessGame, work: GameWork?, hint: Boolean): TinyScene {
    if (game.outcome != GameOutcome.IN_PROGRESS) return TinyScene(chessEnd(game))
    val move = game.lastMove
    val taken = move != null && game.positions[game.positions.size - 2].isCapture(move)
    val moment = when {
        move == null -> null
        // The player has just moved when it is the model's turn.
        game.position.inCheck -> if (game.humanTurn) TinyMood.HAPPY else TinyMood.SURPRISED
        taken -> if (game.humanTurn) TinyMood.HAPPY else TinyMood.SURPRISED
        else -> null
    }
    val rest = when {
        work == GameWork.THINKING || work == GameWork.PREPARING -> TinyMood.THINKING
        hint -> TinyMood.POINTING
        game.lead(game.humanWhite) >= 5 -> TinyMood.WORRIED
        else -> TinyMood.CURIOUS
    }
    return TinyScene(rest, moment, game.moves.size, waiting = game.humanTurn && work == null && !hint)
}

private fun chessEnd(game: ChessGame): TinyMood = when {
    game.humanWins -> TinyMood.CHEER
    game.result.isDraw -> TinyMood.HAPPY
    else -> TinyMood.LOVE
}

internal fun xoScene(board: XoBoard, thinking: Boolean, hint: Boolean): TinyScene {
    if (board.result != XoResult.IN_PROGRESS) return TinyScene(board.result.tinyMood)
    return boardScene(thinking, hint, board.humanTurn, board.moves.length) {
        board.availableMoves.any { board.play(it, human = true)?.result == XoResult.HUMAN_WIN }
    }
}

internal fun connectFourScene(board: ConnectFourBoard, thinking: Boolean, hint: Boolean): TinyScene {
    if (board.result != C4Result.IN_PROGRESS) return TinyScene(
        when (board.result) { C4Result.HUMAN_WIN -> GameOutcome.WIN; C4Result.MODEL_WIN -> GameOutcome.LOSS; else -> GameOutcome.DRAW }.tinyMood
    )
    return boardScene(thinking, hint, board.humanTurn, board.moves.length) {
        board.availableColumns.any { board.play(it, human = true)?.result == C4Result.HUMAN_WIN }
    }
}

private fun boardScene(thinking: Boolean, hint: Boolean, humanTurn: Boolean, moves: Int, humanCanWin: () -> Boolean): TinyScene {
    val danger = humanTurn && humanCanWin()
    return TinyScene(
        rest = when { thinking -> TinyMood.THINKING; hint -> TinyMood.POINTING; danger -> TinyMood.WORRIED; else -> TinyMood.CURIOUS },
        moment = if (danger) TinyMood.SURPRISED else null, key = moves, waiting = humanTurn && !thinking && !hint
    )
}

/** In the word games Tiny is on your side. */
internal fun wordScene(game: WordGame, thinking: Boolean): TinyScene {
    if (game.outcome != GameOutcome.IN_PROGRESS) return TinyScene(game.outcome.tinyMood)
    val right = game.guesses.lastOrNull()?.let { guess -> guess.indices.count { guess[it] == game.secret[it] } }
    val near = game.guesses.lastOrNull()?.any { it in game.secret } == true
    return TinyScene(
        rest = when { thinking -> TinyMood.THINKING; WordGame.MAX_GUESSES - game.guesses.size == 1 -> TinyMood.WORRIED; else -> TinyMood.CURIOUS },
        moment = when {
            game.hints.isNotEmpty() && game.hints.size > game.guesses.size -> TinyMood.POINTING
            right == null -> null
            right >= 3 -> TinyMood.HAPPY
            !near -> TinyMood.CONFUSED
            else -> null
        },
        key = game.guesses.size to game.hints.size, waiting = !thinking
    )
}

internal fun riddleScene(game: RiddleGame, thinking: Boolean): TinyScene {
    if (game.finished) return TinyScene(game.outcome.tinyMood)
    val round = game.round
    val key = listOf(game.index, round.text.isBlank(), round.guesses.size, round.hint != null)
    return when {
        round.state == RiddleRoundState.SOLVED -> TinyScene(TinyMood.HAPPY, TinyMood.CHEER, key)
        round.state == RiddleRoundState.MISSED -> TinyScene(TinyMood.LOVE, null, key)
        thinking || round.text.isBlank() -> TinyScene(TinyMood.THINKING, null, key)
        else -> TinyScene(
            rest = if (RiddleGame.ATTEMPTS - round.guesses.size == 1) TinyMood.WORRIED else TinyMood.CURIOUS,
            // Tiny reads the new riddle out, shakes its head at a wrong guess and points at a clue.
            moment = when { round.hint != null -> TinyMood.POINTING; round.guesses.isNotEmpty() -> TinyMood.CONFUSED; else -> TinyMood.TALKING },
            key = key, waiting = true
        )
    }
}

internal fun twentyScene(game: TwentyQuestions, thinking: Boolean): TinyScene {
    if (game.outcome != GameOutcome.IN_PROGRESS) return TinyScene(game.outcome.tinyMood)
    return TinyScene(
        rest = when { thinking -> TinyMood.THINKING; game.questionsLeft <= 5 -> TinyMood.WORRIED; else -> TinyMood.LISTENING },
        moment = when (game.turns.lastOrNull()?.answer) {
            TwentyAnswer.YES -> TinyMood.HAPPY
            TwentyAnswer.NO -> TinyMood.CONFUSED
            else -> null
        },
        key = game.turns.size, waiting = !thinking
    )
}

internal fun quizScene(game: PaperQuizGame): TinyScene {
    if (game.finished) return TinyScene(game.outcome.tinyMood)
    val chosen = game.answered
    val key = game.index to chosen
    return when {
        chosen == null -> TinyScene(if (game.canHint) TinyMood.CURIOUS else TinyMood.POINTING, null, key, waiting = game.canHint)
        chosen == game.question.answer -> TinyScene(TinyMood.HAPPY, if (game.combo >= 3) TinyMood.CHEER else null, key)
        else -> TinyScene(TinyMood.CURIOUS, TinyMood.CONFUSED, key)
    }
}

/** Plays a [TinyScene]: a wave for hello, each moment as it comes, and a nap when nobody moves. */
@Composable
internal fun rememberGameMood(scene: TinyScene, hello: Boolean = true): TinyMood {
    // Once per game: turning the phone is no new hello.
    var greeted by rememberSaveable { mutableStateOf(false) }
    var passing by remember { mutableStateOf<TinyMood?>(TinyMood.WAVING.takeIf { hello && !greeted && scene.waiting }) }
    LaunchedEffect(Unit) { greeted = true }
    var seen by remember { mutableStateOf(scene.key) }
    var dozing by remember { mutableStateOf(false) }
    LaunchedEffect(scene.key) {
        if (seen == scene.key) {
            // Nothing new: this is the hello of a game that has just been opened.
            if (passing != null) { delay(HELLO_MS); passing = null }
            return@LaunchedEffect
        }
        seen = scene.key
        passing = scene.moment
        if (passing != null) { delay(MOMENT_MS); passing = null }
    }
    LaunchedEffect(scene) {
        dozing = false
        if (!scene.waiting) return@LaunchedEffect
        delay(DOZE_MS)
        dozing = true
    }
    return passing ?: if (dozing) TinyMood.SLEEPY else scene.rest
}

/** Tiny stands on the upper edge of [card], what the game is played on, with [beside] next to it. */
@Composable
internal fun GameStage(scene: TinyScene, size: Dp = 88.dp, beside: @Composable ColumnScope.() -> Unit, card: @Composable () -> Unit) {
    val mood = rememberGameMood(scene)
    val sink = size * TINY_SINK
    Column(verticalArrangement = Arrangement.spacedBy(-sink)) {
        Row(Modifier.fillMaxWidth().zIndex(1f).padding(end = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).padding(bottom = sink + 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp), content = beside)
            // Tiny speaks without a voice here, so its mouth keeps an even rhythm.
            Tiny(mood, Modifier.size(size), energy = { .6f }, stance = TinyStance.ON_EDGE)
        }
        card()
    }
}
