package com.ai.tinymodels.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.ai.tinymodels.core.database.entities.ChatEntity
import com.ai.tinymodels.core.database.entities.DownloadedModelEntity
import com.ai.tinymodels.core.database.entities.GeneratedImageEntity
import com.ai.tinymodels.core.database.entities.ImageBenchmarkEntity
import com.ai.tinymodels.core.database.entities.ImageModelEntity
import com.ai.tinymodels.core.database.entities.MessageEntity
import com.ai.tinymodels.core.database.entities.ModelFileEntity

/**
 * Single source of truth for local persistence.
 *
 * Version 2 adds chat persistence ([ChatEntity] + [MessageEntity]) on top of the
 * original downloaded-models table. Version 5 adds the `model_files` subtable for
 * per-file download tracking ([ModelFileEntity]). Version 6 adds context-compaction
 * columns to `chats` ([ChatEntity.compactedSummary] / `compactedUpToCreatedAt`).
 * Version 9 adds the photo attachment path to `messages`
 * ([MessageEntity.imagePath]) for multimodal models.
 * Version 10 adds `isImported` to `model_files`.
 * Version 12 unifies two independently-shipped v11 schemas (isPinned chats
 * and the model-format column) and adds `format` idempotently.
 * Version 14 adds `thinking` to `messages` for model reasoning output.
 * Version 15 stores the most recent completed/stopped/failed activity snapshot per chat.
 * Version 16 adds private image generation records, models, benchmarks and per-chat backgrounds.
 * Version 17 adds the tools and skills each chat sends to the model.
 */
@Database(
    entities = [
        DownloadedModelEntity::class,
        ModelFileEntity::class,
        ChatEntity::class,
        MessageEntity::class,
        GeneratedImageEntity::class,
        ImageBenchmarkEntity::class,
        ImageModelEntity::class,
        com.ai.tinymodels.core.database.entities.HubImageManifestEntity::class
    ],
    version = 19,
    exportSchema = false
)
abstract class TinyModelsDatabase : RoomDatabase() {
    abstract fun downloadedModelDao(): DownloadedModelDao
    abstract fun modelFileDao(): ModelFileDao
    abstract fun chatDao(): ChatDao
    abstract fun generatedImageDao(): GeneratedImageDao
    abstract fun imageModelDao(): ImageModelDao

    abstract fun hubImageManifestDao(): HubImageManifestDao

    companion object {
        const val NAME = "tiny_models.db"
    }
}
