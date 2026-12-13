package com.ai.tinymodels.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatActivityMigrationTest {
    @Test fun upgradingVersion14KeepsChatsAndMessagesAndStartsWithoutARecordedTimeline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "activity-migration-${UUID.randomUUID()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()

        fun helper(callback: SupportSQLiteOpenHelper.Callback): SupportSQLiteOpenHelper =
            factory.create(SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name).callback(callback).build())

        try {
            helper(object : SupportSQLiteOpenHelper.Callback(14) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE chats (chatId TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL)")
                    db.execSQL("CREATE TABLE messages (messageId TEXT NOT NULL PRIMARY KEY, chatId TEXT NOT NULL, content TEXT NOT NULL)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                    error("Unexpected legacy upgrade")
            }).use { legacy ->
                legacy.writableDatabase.apply {
                    execSQL("INSERT INTO chats VALUES ('chat', 'Original title')")
                    execSQL("INSERT INTO messages VALUES ('answer', 'chat', 'Original answer')")
                }
            }

            helper(object : SupportSQLiteOpenHelper.Callback(15) {
                override fun onCreate(db: SupportSQLiteDatabase) = error("The original DB should still exist")

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    assertEquals(14, oldVersion)
                    assertEquals(15, newVersion)
                    Migrations.MIGRATION_14_15.migrate(db)
                }
            }).use { upgraded ->
                upgraded.writableDatabase.apply {
                    query("SELECT title, replyActivity FROM chats WHERE chatId='chat'").use { row ->
                        assertTrue(row.moveToFirst())
                        assertEquals("Original title", row.getString(0))
                        assertNull(row.getString(1))
                    }
                    query("SELECT content FROM messages WHERE messageId='answer'").use { row ->
                        assertTrue(row.moveToFirst())
                        assertEquals("Original answer", row.getString(0))
                    }
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
