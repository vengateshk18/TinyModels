package com.ai.tinymodels.domain.games

/**
 * How strongly the model plays a board game. The engine rates every legal move and the level
 * decides which of those ratings the model sees and whether a blunder is overruled.
 * [key] is stored with each game and must never change.
 */
enum class GameLevel(val key: String) {
    /** The model alone: every legal move, unrated and shuffled. */
    EASY("easy"),
    /** The engine's top three, notes shown but shuffled; the model's pick stands. */
    MEDIUM("medium"),
    /** The engine's top three, best first; a losing pick is replaced by the best move. */
    HARD("hard"),
    /** Only the engine's best moves; the model chooses among equally strong ones. */
    MASTER("master");

    companion object {
        val DEFAULT = HARD

        fun from(key: String?): GameLevel = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** A stored player side such as "X" or "first", with the game's level after a colon. */
object GameSide {
    private const val SEPARATOR = ':'

    fun encode(side: String, level: GameLevel): String = "$side$SEPARATOR${level.key}"

    /** Rows saved before levels existed have no suffix and play at [GameLevel.DEFAULT]. */
    fun decode(stored: String): Pair<String, GameLevel> {
        val split = stored.indexOf(SEPARATOR)
        return if (split < 0) stored to GameLevel.DEFAULT
        else stored.substring(0, split) to GameLevel.from(stored.substring(split + 1))
    }
}
