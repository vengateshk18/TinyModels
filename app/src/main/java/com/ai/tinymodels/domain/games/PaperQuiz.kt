package com.ai.tinymodels.domain.games

import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.domain.games.chess.outcome
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/** The parts of a Discover paper the quiz needs. */
data class QuizPaper(val id: String, val title: String, val summary: String, val upvotes: Int)

enum class QuizKind { SUMMARY, UPVOTES, MODEL }

/** One multiple-choice question; [prompt] is shown as-is except for [QuizKind.UPVOTES], whose prompt is localized. */
data class QuizQuestion(
    val kind: QuizKind,
    val prompt: String,
    val options: List<String>,
    val answer: Int,
    val paperId: String
)

/** Builds questions from today's papers without a model, so the quiz always works. */
object PaperQuizBuilder {
    private const val OPTIONS = 4
    private val sentence = Regex("""^.*?[.!?](?=\s|$)""")

    fun build(papers: List<QuizPaper>, random: Random, count: Int = 5): List<QuizQuestion> {
        val usable = papers.filter { it.title.isNotBlank() }.distinctBy { it.title }
        if (usable.size < OPTIONS) return emptyList()
        val withSummary = usable.filter { it.summary.isNotBlank() }.shuffled(random)
        val questions = mutableListOf<QuizQuestion>()
        var summaryIndex = 0
        var attempts = 0
        while (questions.size < count && attempts < count * 4) {
            attempts++
            val wantsVotes = questions.size % 3 == 2 || summaryIndex >= withSummary.size
            val question = if (wantsVotes) upvotes(usable, random) else summary(withSummary[summaryIndex++], usable, random)
            if (question != null && questions.none { it.prompt == question.prompt && it.options == question.options }) {
                questions += question
            }
        }
        return questions
    }

    fun summaryOf(paper: QuizPaper): String {
        val text = paper.summary.trim().replace(Regex("\\s+"), " ")
        val first = sentence.find(text)?.value ?: text
        return if (first.length > 240) first.take(237).trimEnd() + "…" else first
    }

    private fun summary(paper: QuizPaper, papers: List<QuizPaper>, random: Random): QuizQuestion {
        val distractors = papers.filter { it.id != paper.id }.shuffled(random).take(OPTIONS - 1)
        val options = (distractors + paper).shuffled(random)
        return QuizQuestion(QuizKind.SUMMARY, summaryOf(paper), options.map(QuizPaper::title),
            options.indexOf(paper), paper.id)
    }

    private fun upvotes(papers: List<QuizPaper>, random: Random): QuizQuestion? {
        val picks = papers.shuffled(random).distinctBy(QuizPaper::upvotes).take(OPTIONS)
        if (picks.size < OPTIONS) return null
        val best = picks.maxBy(QuizPaper::upvotes)
        return QuizQuestion(QuizKind.UPVOTES, "", picks.map(QuizPaper::title), picks.indexOf(best), best.id)
    }
}

object QuizPrompt {
    private val markdown = Regex("[\\x60*_#]")
    private val questionLine = Regex("""^(?:question|q)\s*[:.)-]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val optionLine = Regex("""^\(?([A-D])[).:-]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val answerLine = Regex("""^(?:correct\s+)?answer\s*[:.-]\s*\(?([A-Za-z])\)?.*$""", RegexOption.IGNORE_CASE)

    fun question(paper: QuizPaper): String = buildString {
        appendLine("Paper title: ${paper.title}")
        appendLine("Summary: ${paper.summary.take(1_200)}")
        appendLine()
        appendLine("Write one multiple-choice question that checks if a reader understood this summary.")
        appendLine("Use exactly this format:")
        appendLine("Question: <question>")
        appendLine("A) <option>")
        appendLine("B) <option>")
        appendLine("C) <option>")
        appendLine("D) <option>")
        append("Answer: <letter>")
    }

    /** A model question, or null unless it has a question, four options and a valid answer letter. */
    fun parse(reply: String, paperId: String): QuizQuestion? {
        var prompt: String? = null
        val options = sortedMapOf<Char, String>()
        var answer: Char? = null
        reply.lineSequence().map { it.replace(markdown, "").trim() }.filter(String::isNotEmpty).forEach { line ->
            questionLine.matchEntire(line)?.let { prompt = it.groupValues[1].trim(); return@forEach }
            answerLine.matchEntire(line)?.let { answer = it.groupValues[1].single().uppercaseChar(); return@forEach }
            optionLine.matchEntire(line)?.let { options[it.groupValues[1].single().uppercaseChar()] = it.groupValues[2].trim() }
        }
        val question = prompt?.takeIf { it.length >= 8 } ?: return null
        if (options.keys.toList() != listOf('A', 'B', 'C', 'D')) return null
        val values = options.values.toList()
        if (values.toSet().size != values.size) return null
        val correct = answer?.let { it - 'A' }?.takeIf { it in values.indices } ?: return null
        return QuizQuestion(QuizKind.MODEL, question.take(240), values.map { it.take(140) }, correct, paperId)
    }
}

/** Five questions answered in order; three correct answers win. */
data class PaperQuizGame(
    val questions: List<QuizQuestion>,
    val answers: List<Int?> = questions.map { null },
    val index: Int = 0,
    /** Wrong options a hint has removed, per question. */
    val removed: List<Set<Int>> = questions.map { emptySet() }
) {
    /** One hint per question. */
    val canHint: Boolean get() = answered == null && removed[index].isEmpty() && question.options.size > 2

    /** Takes two wrong options away, or as many as leave one next to the right one. */
    fun withHint(random: Random): PaperQuizGame {
        if (!canHint) return this
        val wrong = question.options.indices.filter { it != question.answer }.shuffled(random).take(minOf(2, question.options.size - 2)).toSet()
        return copy(removed = removed.mapIndexed { position, old -> if (position == index) wrong else old })
    }


    val question: QuizQuestion get() = questions[index]
    val answered: Int? get() = answers.getOrNull(index)
    val score: Int get() = questions.indices.count { answers[it] == questions[it].answer }
    val finished: Boolean get() = questions.isNotEmpty() && answers.all { it != null }
    /** Correct answers in a row counted back from the latest answered question. */
    val combo: Int
        get() = questions.indices.reversed().filter { answers[it] != null }
            .takeWhile { answers[it] == questions[it].answer }.size
    val outcome: GameOutcome
        get() = when {
            !finished -> GameOutcome.IN_PROGRESS
            score * 5 >= questions.size * 3 -> GameOutcome.WIN
            else -> GameOutcome.LOSS
        }

    fun answer(choice: Int): PaperQuizGame? {
        if (answered != null || choice !in question.options.indices || choice in removed[index]) return null
        return copy(answers = answers.mapIndexed { position, value -> if (position == index) choice else value })
    }

    fun next(): PaperQuizGame = if (answered != null && index < questions.lastIndex) copy(index = index + 1) else this

    fun encode(): String = JSONObject().put("index", index).put("questions", JSONArray().apply {
        questions.forEachIndexed { position, question ->
            put(JSONObject().put("kind", question.kind.name).put("prompt", question.prompt)
                .put("options", JSONArray(question.options)).put("answer", question.answer)
                .put("paper", question.paperId).put("chosen", answers[position] ?: -1).put("removed", JSONArray(removed[position])))
        }
    }).toString()

    companion object {
        fun decode(text: String): PaperQuizGame {
            val json = JSONObject(text)
            val items = json.getJSONArray("questions")
            val questions = mutableListOf<QuizQuestion>()
            val answers = mutableListOf<Int?>()
            val removed = mutableListOf<Set<Int>>()
            for (position in 0 until items.length()) {
                val item = items.getJSONObject(position)
                val options = item.getJSONArray("options")
                questions += QuizQuestion(
                    QuizKind.valueOf(item.getString("kind")), item.getString("prompt"),
                    (0 until options.length()).map(options::getString), item.getInt("answer"), item.getString("paper")
                )
                answers += item.optInt("chosen", -1).takeIf { it >= 0 }
                removed += item.optJSONArray("removed")?.let { gone -> (0 until gone.length()).mapTo(mutableSetOf(), gone::getInt) }.orEmpty()
            }
            return PaperQuizGame(questions, answers, json.getInt("index"), removed)
        }
    }
}

/** Reads a stored session's outcome; unreadable sessions count as unfinished. */
object GameOutcomes {
    fun of(kind: GameKind, storedSide: String, position: String): GameOutcome = try {
        val side = GameSide.decode(storedSide).first
        when (kind) {
            GameKind.XO -> when (XoBoard.restore(XoMark.valueOf(side), position).result) {
                XoResult.IN_PROGRESS -> GameOutcome.IN_PROGRESS
                XoResult.HUMAN_WIN -> GameOutcome.WIN
                XoResult.MODEL_WIN -> GameOutcome.LOSS
                XoResult.DRAW -> GameOutcome.DRAW
            }
            GameKind.CONNECT_FOUR -> when (ConnectFourBoard.restore(side == HUMAN_FIRST, position).result) {
                C4Result.IN_PROGRESS -> GameOutcome.IN_PROGRESS
                C4Result.HUMAN_WIN -> GameOutcome.WIN
                C4Result.MODEL_WIN -> GameOutcome.LOSS
                C4Result.DRAW -> GameOutcome.DRAW
            }
            GameKind.WORDS -> WordGame.decode(position).outcome
            GameKind.RIDDLES -> RiddleGame.decode(position).outcome
            GameKind.TWENTY_QUESTIONS -> TwentyQuestions.decode(position).outcome
            GameKind.PAPER_QUIZ -> PaperQuizGame.decode(position).outcome
            GameKind.CHESS -> ChessGame.restore(side == WHITE, position).outcome
        }
    } catch (_: Exception) {
        GameOutcome.IN_PROGRESS
    }

    /** Stored side for a Connect Four game the human opened. */
    const val HUMAN_FIRST = "first"
    const val MODEL_FIRST = "second"

    /** Stored side for a chess game: the player's colour. */
    const val WHITE = "white"
    const val BLACK = "black"
}
