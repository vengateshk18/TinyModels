package com.ai.tinymodels.domain.games

import javax.inject.Inject

internal object XoPrompt {
    private val bareNumber = Regex("""([1-9])[.!]?""")
    private val moveDeclaration = Regex(
        """(?:move\s*:?\s*|my (?:next )?move(?:\s+is\s+|\s*:\s*)|i (?:choose|pick|play|will play)\s+)""" +
            """(?:(?:cell|position)\s+)?([1-9])(?:[.!]?|[.!]\s+.+|\s+because\s+.+)""",
        RegexOption.IGNORE_CASE
    )
    private val markdown = Regex("[\\x60*_]")
    private val option = Regex(
        """(?:(?:option|move|i choose)\s*:?\s*)?([A-I])[.!]?""",
        RegexOption.IGNORE_CASE
    )

    fun move(board: XoBoard): String = buildString {
        appendLine("Tic-tac-toe. Your mark: ${board.humanMark.other}. Opponent: ${board.humanMark}.")
        appendLine(position(board))
        append("Choose one empty cell. Reply with its number only.")
    }

    /** The engine-guided move prompt: the board plus lettered [options] described for [level]. */
    fun guided(board: XoBoard, level: GameLevel, options: List<RatedMove>): String = buildString {
        appendLine("Tic-tac-toe. You play ${board.humanMark.other}. Your opponent plays ${board.humanMark}.")
        appendLine(position(board))
        append(GuidedPrompt.options(level, options) { "cell ${it + 1}" })
    }

    fun retry(options: List<Int>): String = buildString {
        appendLine("Your previous response was invalid. These are the legal tic-tac-toe moves, best choices first:")
        options.forEachIndexed { index, cell -> appendLine("${'A' + index}: cell ${cell + 1}") }
        append("Pick one option and reply with its letter only.")
    }

    fun parseOption(reply: String, options: List<Int>): Int? {
        val line = responseLines(reply).singleOrNull() ?: return null
        val label = option.matchEntire(line)?.groupValues?.get(1)?.single()?.uppercaseChar() ?: return null
        return options.getOrNull(label - 'A')
    }

    /** Asks the model to coach the human on the engine's best move, so the advice is never wrong. */
    fun analysis(board: XoBoard): String {
        val best = XoEngine.rate(board).firstOrNull()
            ?: return "${position(board)}\nThe game is over. Say so in one sentence."
        return "${position(board)}\nThe human plays ${board.humanMark}. A game engine says the best move for the " +
            "human is cell ${best.move + 1}: it ${GuidedPrompt.describe(best.note)}. In at most two sentences, " +
            "explain to the human why that move is strong. Do not play a move."
    }

    fun parse(reply: String, board: XoBoard): Int? {
        val lines = responseLines(reply)
        val matches = lines.mapNotNull { line ->
            val match = moveDeclaration.matchEntire(line)
                ?: if (lines.size == 1) bareNumber.matchEntire(line) else null
            match?.groupValues?.get(1)?.toInt()?.minus(1)
        }
        val cell = matches.distinct().singleOrNull()
        return cell?.takeIf { it in board.availableMoves }
    }

    private fun responseLines(reply: String): List<String> = reply.lineSequence()
        .map(String::trim)
        .filterNot { it.isEmpty() || it.startsWith("\u0060\u0060\u0060") }
        .map { it.replace(markdown, "").trim().removePrefix("- ").trim() }
        .toList()

    private fun position(board: XoBoard): String {
        val grid = board.cells.mapIndexed { index, mark -> mark?.name ?: (index + 1).toString() }
            .chunked(3).joinToString("\n") { it.joinToString(" | ") }
        return "Current board (numbers are empty cells):\n$grid\n" +
            "Empty cells: ${board.availableMoves.joinToString { (it + 1).toString() }}."
    }
}

class ChooseXoMove @Inject constructor(
    private val opponent: XoOpponent,
    private val random: kotlin.random.Random = kotlin.random.Random.Default
) {
    suspend operator fun invoke(game: XoGame): ModelMove? {
        val board = game.board
        if (board.humanTurn || board.result != XoResult.IN_PROGRESS) return null
        val rated = XoEngine.rate(board)
        val options = MovePolicy.options(game.level, rated, random)
        val reply = opponent.respond(game.model, XoPrompt.guided(board, game.level, options), analysis = false)
        return GuidedChoice.settle(game.level, rated, options, reply)
    }
}
