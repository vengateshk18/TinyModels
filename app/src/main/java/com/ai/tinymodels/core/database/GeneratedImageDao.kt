package com.ai.tinymodels.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.ai.tinymodels.core.database.entities.GeneratedImageEntity
import com.ai.tinymodels.core.database.entities.ImageBenchmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GeneratedImageDao {
    @Insert
    suspend fun insert(row: GeneratedImageEntity)

    @Query("SELECT * FROM generated_images WHERE id = :id")
    suspend fun get(id: String): GeneratedImageEntity?

    @Query("SELECT * FROM generated_images WHERE id = :id")
    fun observe(id: String): Flow<GeneratedImageEntity?>

    @Query("SELECT * FROM generated_images ORDER BY createdAt DESC, rowid DESC")
    fun observeAll(): Flow<List<GeneratedImageEntity>>

    @Query("SELECT COUNT(*) FROM generated_images")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM generated_images")
    suspend fun listAll(): List<GeneratedImageEntity>

    @Query("DELETE FROM generated_images WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM generated_images")
    suspend fun deleteAll()

    @Upsert
    suspend fun upsertBenchmark(result: ImageBenchmarkEntity)

    @Query("SELECT * FROM image_benchmarks WHERE modelId = :modelId")
    fun observeBenchmark(modelId: String): Flow<ImageBenchmarkEntity?>

    @Query("SELECT * FROM image_benchmarks")
    fun observeBenchmarks(): Flow<List<ImageBenchmarkEntity>>

    @Query("DELETE FROM image_benchmarks")
    suspend fun clearBenchmarks()

    // Never replace a stale ChatEntity: only the wallpaper column belongs to this feature.
    @Query("SELECT wallpaperPath FROM chats WHERE chatId = :chatId")
    fun observeWallpaper(chatId: String): Flow<String?>

    @Query("SELECT DISTINCT wallpaperPath FROM chats WHERE wallpaperPath IS NOT NULL")
    suspend fun wallpaperPaths(): List<String>

    @Query("UPDATE chats SET wallpaperPath = :path WHERE chatId = :chatId")
    suspend fun updateWallpaper(chatId: String, path: String?): Int

    @Query("UPDATE chats SET wallpaperPath = NULL WHERE wallpaperPath IS NOT NULL")
    suspend fun clearWallpapers()
}
