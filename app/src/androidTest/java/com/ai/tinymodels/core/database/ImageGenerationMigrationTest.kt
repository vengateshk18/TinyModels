package com.ai.tinymodels.core.database

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.tinymodels.core.database.entities.GeneratedImageEntity
import com.ai.tinymodels.core.database.entities.ImageBenchmarkEntity
import com.ai.tinymodels.core.database.entities.ImageModelEntity
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageGenerationMigrationTest {
    @Test
    fun version15UpgradesThroughRoomWithoutLosingChatData() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "image-migration-${UUID.randomUUID()}.db"
        try {
            val legacyCallback = object : SupportSQLiteOpenHelper.Callback(15) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    version15Schema.forEach { db.execSQL(it) }
                    db.execSQL(
                        """INSERT INTO chats VALUES
                        ('chat', 'Old chat', 'text-model', 1, 2, 0, 'AUTO', 0.7, 40, 0.95,
                         2048, 'System', NULL, NULL, 0, 0, 1, 'sealed-activity')"""
                    )
                    db.execSQL(
                        """INSERT INTO messages VALUES
                        ('message', 'chat', 'ASSISTANT', 'Old reply', 2, 2, 1, 3, NULL, NULL, '')"""
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                    error("Legacy fixture should only open at v15")
            }
            FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(name).callback(legacyCallback).build()
            ).use { assertEquals(15, it.writableDatabase.version) }

            // Room validates the actual on-disk schema; do not permit destructive fallback.
            val fixture16To17 = object : Migration(16, 17) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    Migrations.MIGRATION_16_17.migrate(db)
                    // Seed a model as it existed before the provenance column was added.
                    db.execSQL("INSERT INTO image_models (id, addedAtMillis) VALUES ('legacy-image-model', 3)")
                }
            }
            val db = Room.databaseBuilder(context, TinyModelsDatabase::class.java, name)
                .addMigrations(Migrations.MIGRATION_15_16, fixture16To17, Migrations.MIGRATION_17_18, Migrations.MIGRATION_18_19)
                .build()
            try {
                val chat = requireNotNull(db.chatDao().getChat("chat"))
                assertEquals("Old chat", chat.title)
                assertEquals("sealed-activity", chat.replyActivity)
                assertNull(chat.wallpaperPath)
                assertEquals("Old reply", db.chatDao().getMessages("chat").single().content)

                val gallery = db.generatedImageDao()
                assertEquals(1, gallery.updateWallpaper("chat", "/private/wallpaper.png"))
                assertEquals("sealed-activity", db.chatDao().getReplyActivity("chat"))
                assertEquals("/private/wallpaper.png", gallery.observeWallpaper("chat").first())
                val image = GeneratedImageEntity("image", "sealed-metadata", 6)
                gallery.insert(image)
                assertEquals(image, gallery.get(image.id))
                assertEquals(ImageModelEntity("legacy-image-model", 3, isImported = false),
                    db.imageModelDao().get("legacy-image-model"))
                val model = ImageModelEntity("image-model", 4, isImported = true)
                db.imageModelDao().upsert(model)
                assertEquals(model, db.imageModelDao().get(model.id))
                val result = ImageBenchmarkEntity(model.id, 3, 5, 8, 512, 7)
                gallery.upsertBenchmark(result)
                assertEquals(result, gallery.observeBenchmark(model.id).first())
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private companion object {
        // Historical, fresh-install v15 schema. Do not derive it from the migration under test.
        val version15Schema = listOf(
            """CREATE TABLE IF NOT EXISTS `downloaded_models` (`modelId` TEXT NOT NULL, `author` TEXT, `libraryName` TEXT, `pipelineTag` TEXT, `localPath` TEXT NOT NULL, `downloadedAt` INTEGER NOT NULL, PRIMARY KEY(`modelId`))""",
            """CREATE TABLE IF NOT EXISTS `model_files` (`modelId` TEXT NOT NULL, `fileName` TEXT NOT NULL, `status` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `localPath` TEXT, `error` TEXT, `isImported` INTEGER NOT NULL, `format` TEXT NOT NULL, PRIMARY KEY(`modelId`, `fileName`))""",
            """CREATE TABLE IF NOT EXISTS `chats` (`chatId` TEXT NOT NULL, `title` TEXT NOT NULL, `modelId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isArchived` INTEGER NOT NULL, `backend` TEXT NOT NULL, `temperature` REAL NOT NULL, `topK` INTEGER NOT NULL, `topP` REAL NOT NULL, `maxContextTokens` INTEGER NOT NULL, `systemInstruction` TEXT NOT NULL, `compactedSummary` TEXT, `compactedUpToCreatedAt` INTEGER, `compactionCount` INTEGER NOT NULL, `webSearchEnabled` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL, `replyActivity` TEXT, PRIMARY KEY(`chatId`))""",
            """CREATE TABLE IF NOT EXISTS `messages` (`messageId` TEXT NOT NULL, `chatId` TEXT NOT NULL, `role` TEXT NOT NULL, `content` TEXT NOT NULL, `tokenCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `isComplete` INTEGER NOT NULL, `completedAt` INTEGER, `imagePath` TEXT, `webSearchSources` TEXT, `thinking` TEXT NOT NULL, PRIMARY KEY(`messageId`))""",
            """CREATE INDEX IF NOT EXISTS `index_messages_chatId_createdAt` ON `messages` (`chatId`, `createdAt`)""",
        )
    }
}
