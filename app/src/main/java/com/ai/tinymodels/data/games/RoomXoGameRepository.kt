package com.ai.tinymodels.data.games

import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameSide
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoGame
import com.ai.tinymodels.domain.games.XoGameRepository
import com.ai.tinymodels.domain.games.XoMark
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomXoGameRepository @Inject constructor(private val dao: GameSessionDao) : XoGameRepository {
    override fun observeHistory() = dao.observe(KIND).map { rows -> rows.map { it.toGame() } }

    override suspend fun find(id: String): XoGame? = dao.find(id, KIND)?.toGame()

    override suspend fun create(game: XoGame) {
        dao.insert(GameSessionEntity(
            game.id, KIND, game.model.modelId, game.model.fileName, GameSide.encode(game.board.humanMark.name, game.level),
            game.board.moves, game.createdAt, game.updatedAt
        ))
    }

    override suspend fun saveMove(before: XoGame, after: XoBoard, updatedAt: Long): Boolean =
        dao.updatePosition(before.id, KIND, before.board.moves, after.moves, updatedAt) == 1

    override suspend fun delete(id: String) = dao.delete(id, KIND)

    private fun GameSessionEntity.toGame(): XoGame {
        val (mark, level) = GameSide.decode(playerSide)
        return XoGame(
            id, GameModelFile(modelId, fileName), XoBoard.restore(XoMark.valueOf(mark), position),
            createdAt, updatedAt, level
        )
    }

    private companion object {
        const val KIND = "xo"
    }
}
