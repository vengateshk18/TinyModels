package com.ai.tinymodels.feature.games

import kotlinx.coroutines.CancellationException
import androidx.lifecycle.SavedStateHandle
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverSource
import com.ai.tinymodels.data.discover.TodayPaper
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.domain.games.C4Result
import com.ai.tinymodels.domain.games.ChooseConnectFourMove
import com.ai.tinymodels.domain.games.ConnectFourBoard
import com.ai.tinymodels.domain.games.ConnectFourPrompt
import com.ai.tinymodels.domain.games.DailyWord
import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameLevel
import com.ai.tinymodels.domain.games.GameSide
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.GameOutcomes
import com.ai.tinymodels.domain.games.GameSessionStore
import com.ai.tinymodels.domain.games.NoGameModel
import com.ai.tinymodels.domain.games.PaperQuizBuilder
import com.ai.tinymodels.domain.games.PaperQuizGame
import com.ai.tinymodels.domain.games.QuizKind
import com.ai.tinymodels.domain.games.QuizPaper
import com.ai.tinymodels.domain.games.QuizPrompt
import com.ai.tinymodels.domain.games.RiddleBank
import com.ai.tinymodels.domain.games.RiddleGame
import com.ai.tinymodels.domain.games.RiddlePrompt
import com.ai.tinymodels.domain.games.Riddles
import com.ai.tinymodels.domain.games.StoredGame
import com.ai.tinymodels.domain.games.TwentyPrompt
import com.ai.tinymodels.domain.games.TwentyQuestions
import com.ai.tinymodels.domain.games.TwentySecrets
import com.ai.tinymodels.domain.games.WordGame
import com.ai.tinymodels.domain.games.WordHint
import com.ai.tinymodels.domain.games.WordList
import com.ai.tinymodels.domain.games.WordPrompt
import com.ai.tinymodels.domain.games.WordStatus
import com.ai.tinymodels.domain.games.XoOpponent
import com.ai.tinymodels.domain.repository.ModelRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.flow.update

@HiltViewModel
internal class ConnectFourViewModel @Inject constructor(
    savedState: SavedStateHandle,
    store: GameSessionStore,
    models: ModelRepository,
    opponent: XoOpponent,
    private val chooseMove: ChooseConnectFourMove
) : ModelGameViewModel<ConnectFourBoard>(savedState, store, models, opponent, GameKind.CONNECT_FOUR) {
    init { initialize() }

    override fun decode(stored: StoredGame) =
        ConnectFourBoard.restore(GameSide.decode(stored.side).first == GameOutcomes.HUMAN_FIRST, stored.position)

    override fun encode(game: ConnectFourBoard) = game.moves

    override fun outcome(game: ConnectFourBoard) = GameOutcomes.of(
        GameKind.CONNECT_FOUR, if (game.humanFirst) GameOutcomes.HUMAN_FIRST else GameOutcomes.MODEL_FIRST, game.moves
    )

    override suspend fun afterOpen(game: ConnectFourBoard) {
        if (!game.humanTurn && game.result == C4Result.IN_PROGRESS) modelTurn(game)
    }

    fun start(model: GameModelFile, humanFirst: Boolean, level: GameLevel = GameLevel.DEFAULT) =
        startGame(model, GameSide.encode(if (humanFirst) GameOutcomes.HUMAN_FIRST else GameOutcomes.MODEL_FIRST, level)) {
            ConnectFourBoard.start(humanFirst)
        }

    fun drop(column: Int) {
        val snapshot = state.value
        val board = snapshot.game ?: return
        if (!snapshot.modelReady) return
        val next = board.play(column, human = true) ?: return
        mutableState.update { it.copy(modelSays = null, bestMove = null) }
        launchWork(GameWork.SAVING, GameError.SAVE, clearNote = true) {
            if (save(next) && next.result == C4Result.IN_PROGRESS) modelTurn(next)
        }
    }

    fun askAgain() {
        val board = state.value.game ?: return
        if (board.humanTurn || board.result != C4Result.IN_PROGRESS) return
        launchWork(GameWork.THINKING, GameError.MODEL_REPLY) { modelTurn(board) }
    }

    fun useBackupMove() {
        val snapshot = state.value
        val board = snapshot.game ?: return
        if (!snapshot.canUseBackup) return
        val next = board.rankedModelMoves().firstOrNull()?.let { board.play(it, human = false) } ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(next) }
    }

    /** The model's own words about the position. Part of an earned hint, never free. */
    fun analyze() {
        val snapshot = state.value
        if (snapshot.bestMove == null) return
        val board = snapshot.game ?: return
        if (!snapshot.modelReady || !board.humanTurn || board.result != C4Result.IN_PROGRESS) return
        launchWork(GameWork.THINKING, GameError.MODEL_REPLY, clearNote = true) {
            val text = generate(ConnectFourPrompt.analysis(board, chooseMove.bestForHuman(board))).trim()
            if (text.isBlank()) showError(GameError.MODEL_REPLY) else mutableState.update { it.copy(note = text) }
        }
    }

    /** An earned extra: marks the engine's best column. Not stoppable, so the reward always arrives. */
    fun showBestMove() {
        val board = state.value.game ?: return
        if (!board.humanTurn || board.result != C4Result.IN_PROGRESS) return
        launchWork(GameWork.PREPARING, GameError.MODEL_REPLY) {
            val best = chooseMove.bestForHuman(board)
            mutableState.update { it.copy(bestMove = best?.move) }
        }
    }

    private val level: GameLevel
        get() = state.value.stored?.side?.let { GameSide.decode(it).second } ?: GameLevel.DEFAULT

    private suspend fun modelTurn(board: ConnectFourBoard) {
        val model = model ?: return
        setWork(GameWork.THINKING)
        val move = chooseMove(model, board, level)
        val next = move?.let { board.play(it.move, human = false) }
        if (next == null) {
            showError(GameError.INVALID_MOVE)
            return
        }
        setWork(GameWork.SAVING)
        if (save(next)) mutableState.update { it.copy(modelSays = move.why) }
    }
}

@HiltViewModel
internal class WordsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    store: GameSessionStore,
    models: ModelRepository,
    opponent: XoOpponent,
    private val random: Random
) : ModelGameViewModel<WordGame>(savedState, store, models, opponent, GameKind.WORDS) {
    init { initialize() }

    override fun decode(stored: StoredGame) = WordGame.decode(stored.position)
    override fun encode(game: WordGame) = game.encode()
    override fun outcome(game: WordGame) = game.outcome

    fun start(model: GameModelFile) = startGame(model, "") { WordGame.start(WordList.pick(random)) }

    /** The word of the day is played without a model; hints reveal letters instead. */
    override fun createRequested(id: String): StoredGame? = DailyWord.date(id)?.let { date ->
        val now = System.currentTimeMillis()
        StoredGame(id, GameKind.WORDS, NoGameModel, "", WordGame.start(WordList.daily(date)).encode(), now, now)
    }

    /** Returns false at once for a guess that is not five letters or was already tried. */
    fun guess(word: String): Boolean {
        val next = state.value.game?.guess(word) ?: return false
        if (state.value.busy) return false
        launchWork(GameWork.SAVING, GameError.SAVE) { save(next) }
        return true
    }

    /** Uses a hint that was earned but not given yet, because the model was busy. */
    fun hint() {
        val game = state.value.game ?: return
        if (game.status != WordStatus.PLAYING || game.hintsLeft == 0) return
        launchWork(GameWork.THINKING, GameError.MODEL_REPLY) { addHint(game) }
    }

    /** Saves the earned hint before using it, so a failed or stopped reply never loses it. */
    fun rewardHint() {
        val game = state.value.game ?: return
        if (!game.canEarnHint) return
        launchWork(GameWork.SAVING, GameError.MODEL_REPLY) {
            val earned = game.withBonusHint()
            if (!save(earned)) return@launchWork
            setWork(GameWork.THINKING)
            addHint(earned)
        }
    }

    /** Asks the model for a clue; a clue that gives the word away becomes a revealed letter instead. */
    private suspend fun addHint(game: WordGame) {
        val previous = game.hints.filterIsInstance<WordHint.Clue>().map(WordHint.Clue::text)
        val clue = if (state.value.modelReady) WordPrompt.clean(generate(WordPrompt.hint(game.secret, previous)), game.secret)
            else null
        val hint = clue?.takeIf { it !in previous }?.let(WordHint::Clue) ?: game.nextLetterHint() ?: return
        setWork(GameWork.SAVING)
        save(game.withHint(hint))
    }
}

@HiltViewModel
internal class RiddlesViewModel @Inject constructor(
    savedState: SavedStateHandle,
    store: GameSessionStore,
    models: ModelRepository,
    opponent: XoOpponent,
    private val random: Random
) : ModelGameViewModel<RiddleGame>(savedState, store, models, opponent, GameKind.RIDDLES) {
    init { initialize() }

    override fun decode(stored: StoredGame) = RiddleGame.decode(stored.position)
    override fun encode(game: RiddleGame) = game.encode()
    override fun outcome(game: RiddleGame) = game.outcome

    override suspend fun afterOpen(game: RiddleGame) {
        if (game.round.text.isBlank()) write(game)
    }

    fun start(model: GameModelFile) = startGame(model, "") {
        RiddleGame.start(RiddleBank.riddles.indices.shuffled(random).take(RiddleGame.ROUNDS))
    }

    fun guess(text: String) {
        val game = state.value.game ?: return
        if (text.isBlank()) return
        val next = game.guess(text, Riddles.matches(text, RiddleBank.riddles[game.round.riddle])) ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(next) }
    }

    /** An earned extra. Not stoppable, and a model that cannot answer is no reason to go without. */
    fun hint() {
        val game = state.value.game ?: return
        val riddle = RiddleBank.riddles[game.round.riddle]
        if (game.round.hint != null || game.round.state != com.ai.tinymodels.domain.games.RiddleRoundState.PLAYING) return
        launchWork(GameWork.PREPARING, GameError.MODEL_REPLY) {
            val reply = try {
                generate(RiddlePrompt.hint(riddle, game.round.text))
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                ""
            }
            val clue = RiddlePrompt.clean(reply, riddle)
                ?: fallbackHint(riddle.answer)
            setWork(GameWork.SAVING)
            save(game.withHint(clue))
        }
    }

    fun reveal() {
        val game = state.value.game ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(game.reveal()) }
    }

    fun next() {
        val game = state.value.game ?: return
        val next = game.next().takeIf { it != game } ?: return
        launchWork(GameWork.THINKING, GameError.MODEL_REPLY) { write(next) }
    }

    /** Asks the model to write the round's riddle, falling back to the bank's own riddle. */
    private suspend fun write(game: RiddleGame) {
        val riddle = RiddleBank.riddles[game.round.riddle]
        setWork(GameWork.THINKING)
        val text = if (state.value.modelReady) RiddlePrompt.clean(generate(RiddlePrompt.write(riddle)), riddle) else null
        setWork(GameWork.SAVING)
        save(game.withText(text ?: riddle.fallback))
    }

    /** A letter-count clue, used when the model's clue would reveal the answer. */
    private fun fallbackHint(answer: String): String =
        "${answer.first().uppercaseChar()}" + "_".repeat(answer.length - 1).toCharArray().joinToString(" ", prefix = " ")
}

@HiltViewModel
internal class TwentyQuestionsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    store: GameSessionStore,
    models: ModelRepository,
    opponent: XoOpponent,
    private val random: Random
) : ModelGameViewModel<TwentyQuestions>(savedState, store, models, opponent, GameKind.TWENTY_QUESTIONS) {
    init { initialize() }

    override fun decode(stored: StoredGame) = TwentyQuestions.decode(stored.position)
    override fun encode(game: TwentyQuestions) = game.encode()
    override fun outcome(game: TwentyQuestions) = game.outcome

    fun start(model: GameModelFile) = startGame(model, "") {
        TwentyQuestions.start(random.nextInt(TwentySecrets.secrets.size))
    }

    /** Naming the secret wins on the spot; any other question goes to the model. */
    fun ask(question: String) {
        val game = state.value.game ?: return
        val text = question.trim().take(200)
        if (text.isBlank() || game.outcome != GameOutcome.IN_PROGRESS) return
        val secret = TwentySecrets.secrets[game.secret]
        if (TwentyQuestions.names(text, secret)) {
            val next = game.ask(text, com.ai.tinymodels.domain.games.TwentyAnswer.YES, guessed = true) ?: return
            launchWork(GameWork.SAVING, GameError.SAVE) { save(next) }
            return
        }
        launchWork(GameWork.THINKING, GameError.MODEL_REPLY) {
            val answer = TwentyPrompt.parse(generate(TwentyPrompt.answer(secret, text), maxChars = 80))
            if (answer == null) {
                showError(GameError.MODEL_REPLY)
                return@launchWork
            }
            setWork(GameWork.SAVING)
            game.ask(text, answer)?.let { save(it) }
        }
    }

    /** An earned extra: one more letter of the secret. */
    fun hint() {
        val game = state.value.game?.takeIf { it.canHint } ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(game.withHint()) }
    }

    fun giveUp() {
        val game = state.value.game ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(game.giveUp()) }
    }
}

@HiltViewModel
internal class PaperQuizViewModel @Inject constructor(
    savedState: SavedStateHandle,
    store: GameSessionStore,
    models: ModelRepository,
    opponent: XoOpponent,
    private val papers: DiscoverSource,
    private val network: NetworkMonitor,
    private val random: Random
) : ModelGameViewModel<PaperQuizGame>(savedState, store, models, opponent, GameKind.PAPER_QUIZ) {
    init { initialize() }

    override fun decode(stored: StoredGame) = PaperQuizGame.decode(stored.position)
    override fun encode(game: PaperQuizGame) = game.encode()
    override fun outcome(game: PaperQuizGame) = game.outcome

    /** Starts a quiz from today's papers; with a [model], up to two questions are written by it. */
    fun start(model: GameModelFile?) = startGame(model ?: NoGameModel, "") {
        TodayPaper.load(papers, network.isOnline.value, System.currentTimeMillis())
        val entries = papers.cached(DiscoverFeed.PAPERS)?.entries.orEmpty()
        val quizPapers = entries.map { QuizPaper(it.id, it.title, it.takeaway.ifBlank { it.summary }, it.upvotes ?: 0) }
        val local = PaperQuizBuilder.build(quizPapers, random)
        if (local.isEmpty()) {
            showError(GameError.NO_PAPERS)
            return@startGame null
        }
        if (model == null) return@startGame PaperQuizGame(local)
        setWork(GameWork.THINKING)
        var written = 0
        PaperQuizGame(local.map { question ->
            if (question.kind != QuizKind.SUMMARY || written >= MODEL_QUESTIONS) return@map question
            written++
            val paper = quizPapers.first { it.id == question.paperId }
            QuizPrompt.parse(generate(QuizPrompt.question(paper), maxChars = 700), paper.id) ?: question
        })
    }

    /** An earned extra: two wrong answers go away. */
    fun hint() {
        val game = state.value.game?.takeIf { it.canHint } ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(game.withHint(random)) }
    }

    fun answer(choice: Int) {
        val next = state.value.game?.answer(choice) ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(next) }
    }

    fun next() {
        val game = state.value.game ?: return
        val next = game.next().takeIf { it != game } ?: return
        launchWork(GameWork.SAVING, GameError.SAVE) { save(next) }
    }

    private companion object {
        const val MODEL_QUESTIONS = 2
    }
}
