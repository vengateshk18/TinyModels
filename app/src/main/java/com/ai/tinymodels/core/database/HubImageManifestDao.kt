package com.ai.tinymodels.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ai.tinymodels.core.database.entities.HubImageManifestEntity

@Dao
interface HubImageManifestDao {
    @Query("SELECT * FROM hub_image_manifests WHERE id = :id")
    suspend fun get(id: String): HubImageManifestEntity?
    @Query("SELECT * FROM hub_image_manifests")
    suspend fun all(): List<HubImageManifestEntity>
    @Query("SELECT * FROM hub_image_manifests")
    fun observeAll(): kotlinx.coroutines.flow.Flow<List<HubImageManifestEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: HubImageManifestEntity)
    @Query("DELETE FROM hub_image_manifests WHERE id = :id")
    suspend fun delete(id: String)
    @Query("DELETE FROM hub_image_manifests")
    suspend fun clear()
}
