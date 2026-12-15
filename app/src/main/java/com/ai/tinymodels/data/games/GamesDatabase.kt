package com.ai.tinymodels.data.games

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "game_sessions", indices = [Index(value = ["kind", "updatedAt"])])
data class GameSessionEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val modelId: String,
    val fileName: String,
    val playerSide: String,
    val position: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Dao
interface GameSessionDao {
    @Query("SELECT COUNT(*) FROM game_sessions")
    suspend fun count(): Int

    @Query("DELETE FROM game_sessions")
    suspend fun clearAll()

    @Query("SELECT * FROM game_sessions WHERE kind = :kind ORDER BY updatedAt DESC, id DESC")
    fun observe(kind: String): Flow<List<GameSessionEntity>>

    @Query("SELECT * FROM game_sessions ORDER BY updatedAt DESC, id DESC")
    fun observeAll(): Flow<List<GameSessionEntity>>

    @Query("SELECT * FROM game_sessions WHERE id = :id AND kind = :kind")
    suspend fun find(id: String, kind: String): GameSessionEntity?

    @Insert
    suspend fun insert(game: GameSessionEntity)

    @Query("""
        UPDATE game_sessions SET position = :position, updatedAt = :updatedAt
        WHERE id = :id AND kind = :kind AND position = :previousPosition
    """)
    suspend fun updatePosition(
        id: String,
        kind: String,
        previousPosition: String,
        position: String,
        updatedAt: Long
    ): Int

    @Query("DELETE FROM game_sessions WHERE id = :id AND kind = :kind")
    suspend fun delete(id: String, kind: String)
}

/** Games have an independent schema and never require migrating the chat database. */
@Database(entities = [GameSessionEntity::class], version = 1, exportSchema = false)
abstract class GamesDatabase : RoomDatabase() {
    abstract fun sessions(): GameSessionDao

    companion object {
        const val NAME = "tiny_games.db"
    }
}
