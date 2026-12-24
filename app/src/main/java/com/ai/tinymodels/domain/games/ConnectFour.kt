package com.ai.tinymodels.domain.games

import javax.inject.Inject
import kotlin.math.abs

enum class C4Result { IN_PROGRESS, HUMAN_WIN, MODEL_WIN, DRAW }

/**
 * Seven columns by six rows. [moves] holds the column of every disc in order, which is the
 * single source of truth for the position and whose turn it is. Row 0 is the bottom row.
 */
class ConnectFourBoard private constructor(val humanFirst: Boolean, val moves: String) {
    // grid[column][row]: true for a human disc, false for a model disc.
    private val grid: Array<Array<Boolean?>> = Array(COLUMNS) { arrayOfNulls<Boolean>(ROWS) }
    private val heights = IntArray(COLUMNS)

    init {
        moves.forEachIndexed { index, char ->
            val column = char - '0'
            require(column in 0 until COLUMNS && heights[column] < ROWS) { "Invalid Connect Four history" }
            grid[column][heights[column]++] = (index % 2 == 0) == humanFirst
        }
    }

    val humanTurn: Boolean get() = (moves.length % 2 == 0) == humanFirst

    /** Every cell of the first completed line, ordered by column then row. */
    val winningCells: List<Pair<Int, Int>> = findLine()

    val result: C4Result = when {
        winningCells.isNotEmpty() -> if (grid[winningCells[0].first][winningCells[0].second] == true) C4Result.HUMAN_WIN
            else C4Result.MODEL_WIN
        moves.length == COLUMNS * ROWS -> C4Result.DRAW
        else -> C4Result.IN_PROGRESS
    }

    val availableColumns: List<Int>
        get() = if (result != C4Result.IN_PROGRESS) emptyList() else (0 until COLUMNS).filter { heights[it] < ROWS }

    val lastMove: Pair<Int, Int>?
        get() = moves.lastOrNull()?.let { val column = it - '0'; column to heights[column] - 1 }

    fun owner(column: Int, row: Int): Boolean? = grid.getOrNull(column)?.getOrNull(row)

    fun height(column: Int): Int = heights[column]

    fun play(column: Int, human: Boolean): ConnectFourBoard? =
        if (humanTurn == human && column in availableColumns) ConnectFourBoard(humanFirst, moves + ('0' + column)) else null

    /**
     * Columns for the model, best first: win now, block a human win, avoid gifting a win
     * directly above, then prefer central cells that keep the most open lines.
     */
    fun rankedModelMoves(): List<Int> = availableColumns.sortedWith(
        compareByDescending<Int> { score(it) }.thenBy { abs(it - COLUMNS / 2) }
    )

    private fun score(column: Int): Int {
        val row = heights[column]
        if (completes(column, row, human = false)) return 10_000
        if (completes(column, row, human = true)) return 5_000
        var score = (COLUMNS / 2 - abs(column - COLUMNS / 2)) * 4 + openLines(column, row) * 2
        if (row + 1 < ROWS && completes(column, row + 1, human = true)) score -= 2_000
        if (row + 1 < ROWS && completes(column, row + 1, human = false)) score -= 300
        return score
    }

    private fun completes(column: Int, row: Int, human: Boolean): Boolean = DIRECTIONS.any { (dc, dr) ->
        1 + run(column, row, dc, dr, human) + run(column, row, -dc, -dr, human) >= 4
    }

    private fun run(column: Int, row: Int, dc: Int, dr: Int, human: Boolean): Int {
        var count = 0
        var c = column + dc
        var r = row + dr
        while (c in 0 until COLUMNS && r in 0 until ROWS && grid[c][r] == human) {
            count++
            c += dc
            r += dr
        }
        return count
    }

    /** Windows of four through this cell that contain no human disc. */
    private fun openLines(column: Int, row: Int): Int = DIRECTIONS.sumOf { (dc, dr) ->
        (-3..0).count { start ->
            (0 until 4).all { step ->
                val c = column + (start + step) * dc
                val r = row + (start + step) * dr
                c in 0 until COLUMNS && r in 0 until ROWS && grid[c][r] != true
            }
        }
    }

    private fun findLine(): List<Pair<Int, Int>> {
        for (column in 0 until COLUMNS) for (row in 0 until ROWS) {
            val owner = grid[column][row] ?: continue
            for ((dc, dr) in DIRECTIONS) {
                val cells = (0 until 4).map { column + it * dc to row + it * dr }
                if (cells.all { (c, r) -> c in 0 until COLUMNS && r in 0 until ROWS && grid[c][r] == owner }) {
                    return cells.sortedWith(compareBy({ it.first }, { it.second }))
                }
            }
        }
        return emptyList()
    }

    override fun equals(other: Any?): Boolean =
        other is ConnectFourBoard && other.humanFirst == humanFirst && other.moves == moves

    override fun hashCode(): Int = 31 * humanFirst.hashCode() + moves.hashCode()

    companion object {
        const val COLUMNS = 7
        const val ROWS = 6
        private val DIRECTIONS = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)

        fun start(humanFirst: Boolean) = ConnectFourBoard(humanFirst, "")

        fun restore(humanFirst: Boolean, moves: String) = ConnectFourBoard(humanFirst, moves)
    }
}

/** Prompts and reply parsing for a model playing O against the human's X. */
object ConnectFourPrompt {
    private val markdown = Regex("[\\x60*_]")
    private val columnReply = Regex("""(?:(?:my\s+)?(?:move|column|col|play|i\s+(?:choose|pick|play))\s*(?:is|:)?\s*)?([1-9])[.!]?""",
        RegexOption.IGNORE_CASE)
    private val option = Regex("""(?:(?:option|choice)\s*:?\s*)?([A-G])[.!)]?""", RegexOption.IGNORE_CASE)

    fun move(board: ConnectFourBoard): String = buildString {
        appendLine("Connect Four. You play O. Your opponent plays X. A disc falls to the lowest empty row of its column.")
        appendLine("Make four in a row horizontally, vertically or diagonally. Block X from doing the same.")
        append(position(board))
        append("Reply with one open column number only.")
    }

    /** The engine-guided move prompt: the board plus lettered [options] described for [level]. */
    fun guided(board: ConnectFourBoard, level: GameLevel, options: List<RatedMove>): String = buildString {
        appendLine("Connect Four. You play O. Your opponent plays X. A disc falls to the lowest empty row of its column.")
        append(position(board))
        append(GuidedPrompt.options(level, options) { "column ${it + 1}" })
    }

    /** Asks the model to coach the human on [best], the engine's column for X. */
    fun analysis(board: ConnectFourBoard, best: RatedMove?): String = position(board) +
        if (best == null) "The human plays X. In at most two sentences, describe the strongest column for X and why. Do not play a move."
        else "The human plays X. A game engine says the best column for the human is column ${best.move + 1}: it " +
            "${GuidedPrompt.describe(best.note)}. In at most two sentences, explain to the human why. Do not play a move."

    fun retry(options: List<Int>): String = buildString {
        appendLine("Your previous reply was not a legal Connect Four move. These are the legal moves, best first:")
        options.take(7).forEachIndexed { index, column -> appendLine("${'A' + index}: column ${column + 1}") }
        append("Pick one option and reply with its letter only.")
    }

    fun parse(reply: String, board: ConnectFourBoard): Int? {
        val line = lines(reply).singleOrNull() ?: return null
        val column = columnReply.matchEntire(line)?.groupValues?.get(1)?.toInt()?.minus(1) ?: return null
        return column.takeIf { it in board.availableColumns }
    }

    fun parseOption(reply: String, options: List<Int>): Int? {
        val line = lines(reply).singleOrNull() ?: return null
        val label = option.matchEntire(line)?.groupValues?.get(1)?.single()?.uppercaseChar() ?: return null
        return options.getOrNull(label - 'A')
    }

    private fun lines(reply: String): List<String> = reply.lineSequence()
        .map { it.replace(markdown, "").trim() }
        .filterNot { it.isEmpty() || it.startsWith("```") }
        .toList()

    private fun position(board: ConnectFourBoard): String = buildString {
        appendLine("Board (row 6 is the top, row 1 the bottom; X = opponent, O = you, . = empty):")
        for (row in ConnectFourBoard.ROWS - 1 downTo 0) {
            append(row + 1)
            for (column in 0 until ConnectFourBoard.COLUMNS) {
                append(' ')
                append(when (board.owner(column, row)) { true -> 'X'; false -> 'O'; null -> '.' })
            }
            appendLine()
        }
        appendLine("  " + (1..ConnectFourBoard.COLUMNS).joinToString(" "))
        appendLine("Open columns: ${board.availableColumns.joinToString { (it + 1).toString() }}.")
    }
}

/** Asks the model to pick one of the engine's columns for its level. */
class ChooseConnectFourMove @Inject constructor(
    private val opponent: XoOpponent,
    private val random: kotlin.random.Random = kotlin.random.Random.Default,
    private val dispatchers: com.ai.tinymodels.core.common.DispatcherProvider =
        com.ai.tinymodels.core.common.DefaultDispatcherProvider()
) {
    suspend operator fun invoke(model: GameModelFile, board: ConnectFourBoard, level: GameLevel): ModelMove? {
        if (board.humanTurn || board.result != C4Result.IN_PROGRESS) return null
        val rated = kotlinx.coroutines.withContext(dispatchers.default) { ConnectFourEngine.forLevel(level).rate(board) }
        val options = MovePolicy.options(level, rated, random)
        val reply = opponent.respond(model, ConnectFourPrompt.guided(board, level, options), analysis = false)
        return GuidedChoice.settle(level, rated, options, reply)
    }

    /** The engine's best column for the human, used to ground the model's coaching. */
    suspend fun bestForHuman(board: ConnectFourBoard): RatedMove? {
        if (!board.humanTurn || board.result != C4Result.IN_PROGRESS) return null
        return kotlinx.coroutines.withContext(dispatchers.default) {
            ConnectFourEngine.forLevel(GameLevel.HARD).rate(board).firstOrNull()
        }
    }
}
