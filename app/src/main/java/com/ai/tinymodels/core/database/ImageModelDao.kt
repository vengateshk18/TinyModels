package com.ai.tinymodels.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ai.tinymodels.core.database.entities.ImageModelEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ImageModelDao {
    @Query("SELECT * FROM image_models ORDER BY addedAtMillis DESC, id")
    fun observeAll(): Flow<List<ImageModelEntity>>

    @Query("SELECT * FROM image_models WHERE id = :id")
    suspend fun get(id: String): ImageModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ImageModelEntity)

    @Query("DELETE FROM image_models WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM image_models")
    suspend fun clear()
}
