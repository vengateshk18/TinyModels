package com.ai.tinymodels.data.games

import com.ai.tinymodels.domain.games.GameKind
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameOutcomes
import com.ai.tinymodels.domain.games.GameRecord
import com.ai.tinymodels.domain.games.GameRecordSource
import com.ai.tinymodels.domain.games.GameSessionStore
import com.ai.tinymodels.domain.games.StoredGame
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Stores every game kind in the shared game_sessions table; XO keeps its own repository on the same rows. */
class RoomGameSessionStore @Inject constructor(private val dao: GameSessionDao) : GameSessionStore, GameRecordSource {
    override fun observe(kind: GameKind): Flow<List<StoredGame>> =
        dao.observe(kind.key).map { rows -> rows.mapNotNull { it.toStored() } }

    override suspend fun find(kind: GameKind, id: String): StoredGame? = dao.find(id, kind.key)?.toStored()

    override suspend fun create(game: StoredGame) = dao.insert(GameSessionEntity(
        game.id, game.kind.key, game.model.modelId, game.model.fileName, game.side, game.position,
        game.createdAt, game.updatedAt
    ))

    override suspend fun update(before: StoredGame, position: String, updatedAt: Long): Boolean =
        dao.updatePosition(before.id, before.kind.key, before.position, position, updatedAt) == 1

    override suspend fun delete(kind: GameKind, id: String) = dao.delete(id, kind.key)

    override fun observeRecords(): Flow<List<GameRecord>> = dao.observeAll().map { rows ->
        rows.mapNotNull { row ->
            val kind = GameKind.from(row.kind) ?: return@mapNotNull null
            GameRecord(row.id, kind, GameModelFile(row.modelId, row.fileName),
                GameOutcomes.of(kind, row.playerSide, row.position), row.createdAt, row.updatedAt)
        }
    }

    private fun GameSessionEntity.toStored(): StoredGame? = GameKind.from(kind)?.let { gameKind ->
        StoredGame(id, gameKind, GameModelFile(modelId, fileName), playerSide, position, createdAt, updatedAt)
    }
}
