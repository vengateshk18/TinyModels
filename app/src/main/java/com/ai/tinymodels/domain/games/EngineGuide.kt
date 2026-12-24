package com.ai.tinymodels.domain.games

import kotlin.random.Random

/** What the engine found about one move, from the model's side. */
enum class MoveNote { WINS_NOW, BLOCKS_WIN, WINNING, STRONG, EVEN, RISKY, LOSING }

/** One legal move with the engine's score for the model; higher is better. */
data class RatedMove(val move: Int, val score: Int, val note: MoveNote)

/** The move the model ends up playing; [why] is its own one-line reason, if it gave one. */
data class ModelMove(val move: Int, val why: String?, val byEngine: Boolean)

/** A parsed reply: the zero-based option index and the model's optional reason. */
data class OptionReply(val index: Int, val why: String?)

object MovePolicy {
    /** The options shown to the model at [level], given engine ratings sorted best first. */
    fun options(level: GameLevel, rated: List<RatedMove>, random: Random): List<RatedMove> = when (level) {
        GameLevel.EASY -> rated.shuffled(random)
        GameLevel.MEDIUM -> rated.take(SHOWN).shuffled(random)
        GameLevel.HARD -> rated.take(SHOWN)
        GameLevel.MASTER -> rated.filter { it.score == rated.first().score }.take(SHOWN)
    }

    /** The move actually played when the model picked [picked] (null when its reply was unreadable). */
    fun settle(level: GameLevel, rated: List<RatedMove>, picked: RatedMove?): RatedMove {
        val best = rated.first()
        if (picked == null) return best
        val guarded = level == GameLevel.HARD || level == GameLevel.MASTER
        return if (guarded && isBlunder(picked, best)) best else picked
    }

    /** Losing when a safe move exists, or missing a forced win. */
    private fun isBlunder(picked: RatedMove, best: RatedMove): Boolean =
        (picked.note == MoveNote.LOSING && best.note != MoveNote.LOSING) ||
            (best.note.wins && !picked.note.wins)

    private val MoveNote.wins get() = this == MoveNote.WINS_NOW || this == MoveNote.WINNING

    private const val SHOWN = 3
}

object MoveReply {
    private val markdown = Regex("[\\x60*_#]")
    private val moveLine = Regex(
        """(?:(?:move|option|choice|answer|pick)\s*:?\s*)?([A-Za-z])""" +
            """(?:[.!]?|[.!]?\s*[(:\-\u2013\u2014)].*|[.!,]?\s+(?:because|since)\s+(.+))""",
        RegexOption.IGNORE_CASE
    )
    private val reasonLine = Regex("""(?:why|reason)\s*:\s*(.+)""", RegexOption.IGNORE_CASE)

    fun parse(reply: String, optionCount: Int): OptionReply? {
        val lines = reply.lineSequence()
            .map { it.replace(markdown, "").trim() }
            .filterNot { it.isEmpty() || it.startsWith("```") }
            .toList()
        val moves = lines.mapNotNull { line -> moveLine.matchEntire(line) }
        val letters = moves.map { it.groupValues[1].uppercase() }.distinct()
        val letter = letters.singleOrNull()?.single() ?: return null
        val index = letter - 'A'
        if (index !in 0 until optionCount) return null
        val because = moves.firstNotNullOfOrNull { it.groupValues[2].takeIf(String::isNotBlank) }
        val why = lines.firstNotNullOfOrNull { reasonLine.matchEntire(it)?.groupValues?.get(1) } ?: because
        return OptionReply(index, why?.trim()?.take(MAX_REASON)?.takeIf(String::isNotBlank))
    }

    private const val MAX_REASON = 160
}

/** The shared part of every engine-guided move prompt. */
object GuidedPrompt {
    fun options(level: GameLevel, options: List<RatedMove>, label: (Int) -> String): String = buildString {
        appendLine(if (level == GameLevel.EASY) "Legal moves:" else "A game engine checked every legal move. Your best options:")
        options.forEachIndexed { index, option ->
            append("${'A' + index}: ${label(option.move)}")
            if (level != GameLevel.EASY) append(" - ${describe(option.note)}")
            appendLine()
        }
        appendLine(
            if (level == GameLevel.EASY) "Pick the move you think is strongest."
            else "Pick the strongest option. Trust the engine notes."
        )
        appendLine("Reply in exactly this format:")
        appendLine("Move: <letter>")
        append("Why: <one short sentence to your opponent>")
    }

    fun describe(note: MoveNote): String = when (note) {
        MoveNote.WINS_NOW -> "wins immediately"
        MoveNote.BLOCKS_WIN -> "blocks the opponent's winning move"
        MoveNote.WINNING -> "leads to a forced win"
        MoveNote.STRONG -> "builds a strong position"
        MoveNote.EVEN -> "keeps the game balanced"
        MoveNote.RISKY -> "weaker, gives the opponent chances"
        MoveNote.LOSING -> "loses, the opponent can force a win"
    }
}

/** Turns the model's reply into the move actually played at [level]. */
object GuidedChoice {
    fun settle(level: GameLevel, rated: List<RatedMove>, options: List<RatedMove>, reply: String): ModelMove {
        val parsed = MoveReply.parse(reply, options.size)
        val picked = parsed?.let { options[it.index] }
        val played = MovePolicy.settle(level, rated, picked ?: options.first())
        val byEngine = picked == null || played != picked
        return ModelMove(played.move, parsed?.why?.takeUnless { byEngine }, byEngine)
    }
}
