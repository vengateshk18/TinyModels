package com.ai.tinymodels.domain.games

import kotlinx.coroutines.flow.Flow

/** Every game in the Games tab; [key] is the stored session kind and must never change. */
enum class GameKind(val key: String) {
    XO("xo"), CONNECT_FOUR("connect4"), WORDS("words"), RIDDLES("riddles"),
    TWENTY_QUESTIONS("twenty"), PAPER_QUIZ("quiz"), CHESS("chess");

    companion object {
        fun from(key: String): GameKind? = entries.firstOrNull { it.key == key }
    }
}

/** A finished or ongoing game from the player's point of view. */
enum class GameOutcome { IN_PROGRESS, WIN, LOSS, DRAW }

data class GameRecord(
    val id: String,
    val kind: GameKind,
    val model: GameModelFile,
    val outcome: GameOutcome,
    val createdAt: Long,
    val updatedAt: Long
)

interface GameRecordSource {
    /** All games of every kind, newest first. */
    fun observeRecords(): Flow<List<GameRecord>>
}

/** A saved game of any kind; [position] is the game's own encoded state. */
data class StoredGame(
    val id: String,
    val kind: GameKind,
    val model: GameModelFile,
    val side: String,
    val position: String,
    val createdAt: Long,
    val updatedAt: Long
)

interface GameSessionStore {
    fun observe(kind: GameKind): Flow<List<StoredGame>>
    suspend fun find(kind: GameKind, id: String): StoredGame?
    suspend fun create(game: StoredGame)
    /** Saves [position] only if the stored game still matches [before]; false when it moved on. */
    suspend fun update(before: StoredGame, position: String, updatedAt: Long): Boolean
    suspend fun delete(kind: GameKind, id: String)
}

/** Model used for games played without one, such as a quiz built only from papers. */
val NoGameModel = GameModelFile("", "")
