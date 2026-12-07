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

    fun analysis(board: XoBoard): String =
        "${position(board)}\nThe human plays ${board.humanMark}. Briefly describe the strongest " +
            "available move for the human and why, in at most two sentences. Do not play a move."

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

class ChooseXoMove @Inject constructor(private val opponent: XoOpponent) {
    suspend operator fun invoke(game: XoGame): Int? {
        if (game.board.humanTurn || game.board.result != XoResult.IN_PROGRESS) return null
        val reply = opponent.respond(game.model, XoPrompt.move(game.board), analysis = false)
        XoPrompt.parse(reply, game.board)?.let { return it }
        val options = game.board.rankedModelMoves()
        val retry = opponent.respond(game.model, XoPrompt.retry(options), analysis = false)
        return XoPrompt.parseOption(retry, options) ?: XoPrompt.parse(retry, game.board)
    }
}
