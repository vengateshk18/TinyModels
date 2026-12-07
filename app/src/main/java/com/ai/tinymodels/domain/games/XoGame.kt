package com.ai.tinymodels.domain.games

import kotlinx.coroutines.flow.Flow

data class GameModelFile(val modelId: String, val fileName: String)

data class XoGame(
    val id: String,
    val model: GameModelFile,
    val board: XoBoard,
    val createdAt: Long,
    val updatedAt: Long
)

interface XoGameRepository {
    fun observeHistory(): Flow<List<XoGame>>
    suspend fun find(id: String): XoGame?
    suspend fun create(game: XoGame)
    /** Fails if the game has moved on or was removed while the model was responding. */
    suspend fun saveMove(before: XoGame, after: XoBoard, updatedAt: Long): Boolean
    suspend fun delete(id: String)
}

interface XoOpponent {
    suspend fun load(model: GameModelFile, onProgress: (Float) -> Unit)
    suspend fun respond(model: GameModelFile, prompt: String, analysis: Boolean): String
}

class XoModelMissing : IllegalStateException()
class XoModelLoadFailed : IllegalStateException()
