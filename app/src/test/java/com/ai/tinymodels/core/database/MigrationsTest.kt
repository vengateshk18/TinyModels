package com.ai.tinymodels.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import android.database.Cursor
import org.junit.Test

/**
 * The two release lines shipped their own v11 (one added isPinned, one added
 * model_files.format). MIGRATION_11_12 must add each column only if it is
 * missing — it must not crash a user upgrading from either.
 */
class MigrationsTest {

    @Test fun createsHubManifestTableWithoutRebuildingInstalledModels() {
        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        Migrations.MIGRATION_18_19.migrate(db)
        verify(exactly = 1) { db.execSQL(match { it.contains("CREATE TABLE IF NOT EXISTS hub_image_manifests") &&
            it.contains("licenseHash TEXT NOT NULL") && it.contains("sha256 TEXT NOT NULL") }) }
        verify(exactly = 0) { db.execSQL(match { it.contains("DROP TABLE") }) }
    }

    private fun cursorWithColumns(vararg columns: String): Cursor = mockk {
        every { getColumnIndexOrThrow("name") } returns 0
        every { moveToNext() } returnsMany columns.map { true } + listOf(false)
        every { getString(0) } returnsMany columns.toList()
        every { close() } returns Unit
    }

    private fun db(modelFileColumns: List<String>, chatColumns: List<String>): SupportSQLiteDatabase = mockk {
        every { query("PRAGMA table_info(model_files)") } returns cursorWithColumns(*modelFileColumns.toTypedArray())
        every { query("PRAGMA table_info(chats)") } returns cursorWithColumns(*chatColumns.toTypedArray())
        every { execSQL(any()) } returns Unit
    }

    @Test
    fun `adds format when model_files lacks it (fork shipped isPinned path)`() {
        val db = db(
            modelFileColumns = listOf("modelId", "fileName"),
            chatColumns = listOf("id", "title", "isPinned")
        )
        Migrations.MIGRATION_11_12.migrate(db)
        verify { db.execSQL("ALTER TABLE model_files ADD COLUMN format TEXT NOT NULL DEFAULT 'LITERTLM'") }
        verify(exactly = 0) { db.execSQL(match { it.contains("isPinned") }) }
    }

    @Test
    fun `adds isPinned when chats lacks it (fork shipped format path)`() {
        val db = db(
            modelFileColumns = listOf("modelId", "fileName", "format"),
            chatColumns = listOf("id", "title")
        )
        Migrations.MIGRATION_11_12.migrate(db)
        verify { db.execSQL("ALTER TABLE chats ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0") }
        verify(exactly = 0) { db.execSQL(match { it.contains("model_files") }) }
    }

    @Test
    fun `adds both columns when neither is present (fresh v11 from main)`() {
        val db = db(
            modelFileColumns = listOf("modelId", "fileName"),
            chatColumns = listOf("id", "title")
        )
        Migrations.MIGRATION_11_12.migrate(db)
        verify { db.execSQL("ALTER TABLE model_files ADD COLUMN format TEXT NOT NULL DEFAULT 'LITERTLM'") }
        verify { db.execSQL("ALTER TABLE chats ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0") }
    }

    @Test
    fun `adds nothing when both columns already exist (fork that already ran the real v12)`() {
        val db = db(
            modelFileColumns = listOf("modelId", "fileName", "format"),
            chatColumns = listOf("id", "title", "isPinned")
        )
        Migrations.MIGRATION_11_12.migrate(db)
        verify(exactly = 0) { db.execSQL(any<String>()) }
    }

    @Test
    fun `migration 12 to 13 adds webSearchSources to messages`() {
        val db = mockk<SupportSQLiteDatabase> {
            every { execSQL(any()) } returns Unit
        }
        Migrations.MIGRATION_12_13.migrate(db)
        verify { db.execSQL("ALTER TABLE messages ADD COLUMN webSearchSources TEXT") }
    }

    @Test
    fun `migration 13 to 14 adds thinking to messages`() {
        val db = mockk<SupportSQLiteDatabase> {
            every { execSQL(any()) } returns Unit
        }
        Migrations.MIGRATION_13_14.migrate(db)
        verify { db.execSQL("ALTER TABLE messages ADD COLUMN thinking TEXT NOT NULL DEFAULT ''") }
    }

    @Test
    fun `migration 14 to 15 adds only nullable chat activity`() {
        val db = mockk<SupportSQLiteDatabase>(relaxUnitFun = true)
        Migrations.MIGRATION_14_15.migrate(db)
        io.mockk.verifySequence { db.execSQL("ALTER TABLE chats ADD COLUMN replyActivity TEXT") }
    }

    @Test fun `migration 15 to 16 creates image tables without rewriting chats`() {
        val db = mockk<SupportSQLiteDatabase>(relaxUnitFun = true)
        Migrations.MIGRATION_15_16.migrate(db)
        verify { db.execSQL("ALTER TABLE chats ADD COLUMN wallpaperPath TEXT") }
        for (name in listOf("generated_images", "image_models", "image_benchmarks")) {
            verify { db.execSQL(match { it.contains("CREATE TABLE IF NOT EXISTS $name") }) }
        }
        verify(exactly = 0) { db.execSQL(match { it.contains("DROP TABLE") || it.contains("DELETE FROM") }) }
    }

    @Test fun `migration 16 to 17 adds the per-chat tool selection`() {
        val db = mockk<SupportSQLiteDatabase>(relaxUnitFun = true)
        Migrations.MIGRATION_16_17.migrate(db)
        io.mockk.verifySequence { db.execSQL("ALTER TABLE chats ADD COLUMN toolSelection TEXT NOT NULL DEFAULT ''") }
    }

    @Test fun `migration 17 to 18 leaves unknown legacy model origins untagged`() {
        val db = mockk<SupportSQLiteDatabase>(relaxUnitFun = true)
        Migrations.MIGRATION_17_18.migrate(db)
        io.mockk.verifySequence { db.execSQL("ALTER TABLE image_models ADD COLUMN isImported INTEGER NOT NULL DEFAULT 0") }
    }

    @Test fun `the database opens at version 19 with all new migrations registered`() {
        val database = java.io.File("src/main/java/com/ai/tinymodels/core/database/TinyModelsDatabase.kt").readText()
        val module = java.io.File("src/main/java/com/ai/tinymodels/di/DatabaseModule.kt").readText()
        org.junit.Assert.assertTrue(database.contains("version = 19,"))
        org.junit.Assert.assertTrue(module.contains("Migrations.MIGRATION_16_17"))
        org.junit.Assert.assertTrue(module.contains("Migrations.MIGRATION_17_18"))
        org.junit.Assert.assertTrue(module.contains("Migrations.MIGRATION_18_19"))
    }
}
