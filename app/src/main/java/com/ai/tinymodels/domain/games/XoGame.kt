package com.ai.tinymodels.domain.games

import kotlinx.coroutines.flow.Flow

data class GameModelFile(val modelId: String, val fileName: String)

data class XoGame(
    val id: String,
    val model: GameModelFile,
    val board: XoBoard,
    val createdAt: Long,
    val updatedAt: Long,
    val level: GameLevel = GameLevel.DEFAULT
)

interface XoGameRepository {
    fun observeHistory(): Flow<List<XoGame>>
    suspend fun find(id: String): XoGame?
    suspend fun create(game: XoGame)
    /** Fails if the game has moved on or was removed while the model was responding. */
    suspend fun saveMove(before: XoGame, after: XoBoard, updatedAt: Long): Boolean
    suspend fun delete(id: String)
}

/** The on-device model every game plays or talks to. */
interface XoOpponent {
    /** A live game may still need the warm model after the current turn. */
    suspend fun retainModelFor(lifetime: kotlinx.coroutines.Job) {}

    suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit)
    suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String

    /** Free text such as a clue, a riddle or a quiz question, capped at [maxChars]. */
    suspend fun generate(model: GameModelFile, prompt: String, maxChars: Int = 420): String =
        respond(model, prompt, analysis = true)
}

/** Status belongs to one game action, never to other games, chats, or the process. */
internal class GameTurnProgress(val onQueued: (Boolean) -> Unit) :
    kotlin.coroutines.AbstractCoroutineContextElement(Key) {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<GameTurnProgress>
}

class GameServerBusy : IllegalStateException()
class XoModelMissing : IllegalStateException()
class XoModelLoadFailed : IllegalStateException()
