package com.ai.tinymodels.core.database

import android.database.Cursor
import androidx.room.RoomOpenDelegate
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.db.SupportSQLiteDatabase
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Runs the real migrations on a real SQLite database: fill the tables as a released app left them, update,
 * then let Room's own check compare the result with today's entities and see that every row is still there.
 */
class MigrationRunTest {
    /** Database versions people can have, from the release tags. Add the new one when a release is tagged. */
    private val released = listOf(10, 11, 13, 14, 15, 19)

    private val sql: Connection = DriverManager.getConnection("jdbc:sqlite::memory:")
    private val room: RoomOpenDelegate = TinyModelsDatabase_Impl::class.java.getDeclaredMethod("createOpenDelegate")
        .apply { isAccessible = true }.invoke(TinyModelsDatabase_Impl()) as RoomOpenDelegate

    @After fun close() = sql.close()

    @Test fun `every released version keeps its chats messages and models`() {
        for (version in released) {
            fresh()
            createVersion10()
            migrate(from = 10, to = version)
            fill()
            val before = rows()
            migrate(from = version, to = room.version)
            assertRoomAccepts("from version $version")
            assertEquals("rows after updating from version $version", before, rows())
        }
    }

    @Test fun `the other version 11 that was never pinned updates too`() {
        createVersion10()
        exec("ALTER TABLE model_files ADD COLUMN format TEXT NOT NULL DEFAULT 'LITERTLM'")
        fill()
        exec("UPDATE model_files SET format = 'GGUF'")
        val before = rows()
        migrate(from = 11, to = room.version)
        assertRoomAccepts("from the other version 11")
        assertEquals(before, rows())
        assertEquals(listOf("GGUF"), list("SELECT format FROM model_files"))
    }

    @Test fun `version 4 splits its file list into one row per file`() {
        createVersion4()
        exec("INSERT INTO downloaded_models VALUES ('a/b', 'a', NULL, NULL, '/models/a', 5, 'one.gguf' || char(10) || 'two.gguf', 9)")
        exec("INSERT INTO chats VALUES ('c1', 'Hello', 'a/b', 1, 2, 0, 'AUTO', 0.7, 40, 0.95, 2048, 'Be kind')")
        migrate(from = 4, to = room.version)
        assertRoomAccepts("from version 4")
        assertEquals(listOf("one.gguf|DOWNLOADED|/models/a", "two.gguf|DOWNLOADED|/models/a"),
            list("SELECT fileName || '|' || status || '|' || localPath FROM model_files ORDER BY fileName"))
        assertEquals(listOf("a/b|/models/a|5"), list("SELECT modelId || '|' || localPath || '|' || downloadedAt FROM downloaded_models"))
        assertEquals(listOf("Hello"), list("SELECT title FROM chats"))
    }

    @Test fun `there is exactly one step between each version and the next`() =
        assertEquals((4 until room.version).map { it to it + 1 }, Migrations.ALL.map { it.startVersion to it.endVersion })

    @Test fun `only versions that were never released may be wiped`() {
        assertEquals("1, 2 and 3 have no migration", listOf(1, 2, 3), Migrations.WIPED_VERSIONS.toList())
        assertTrue(released.none { it in Migrations.WIPED_VERSIONS })
        val module = File("src/main/java/com/ai/tinymodels/di/DatabaseModule.kt").readText()
        assertFalse("a missing step must never delete chats", module.contains("fallbackToDestructiveMigration("))
        assertTrue(module.contains("fallbackToDestructiveMigrationFrom(dropAllTables = true, *Migrations.WIPED_VERSIONS)"))
        assertTrue(module.contains("addMigrations(*Migrations.ALL)"))
    }

    // ---- The tables of 1.0.0, the first release ----

    private fun createVersion10() {
        exec("CREATE TABLE downloaded_models (modelId TEXT NOT NULL, author TEXT, libraryName TEXT, pipelineTag TEXT, localPath TEXT NOT NULL, downloadedAt INTEGER NOT NULL, PRIMARY KEY(modelId))")
        exec("CREATE TABLE model_files (modelId TEXT NOT NULL, fileName TEXT NOT NULL, status TEXT NOT NULL, sizeBytes INTEGER NOT NULL, localPath TEXT, error TEXT, isImported INTEGER NOT NULL, PRIMARY KEY(modelId, fileName))")
        exec("CREATE TABLE chats ($CHATS_4, compactedSummary TEXT, compactedUpToCreatedAt INTEGER, compactionCount INTEGER NOT NULL, webSearchEnabled INTEGER NOT NULL, PRIMARY KEY(chatId))")
        exec("CREATE TABLE messages ($MESSAGES_4, imagePath TEXT, PRIMARY KEY(messageId))")
        exec(MESSAGE_INDEX)
    }

    private fun createVersion4() {
        exec("CREATE TABLE downloaded_models (modelId TEXT NOT NULL, author TEXT, libraryName TEXT, pipelineTag TEXT, localPath TEXT NOT NULL, downloadedAt INTEGER NOT NULL, files TEXT NOT NULL, sizeBytes INTEGER NOT NULL, PRIMARY KEY(modelId))")
        exec("CREATE TABLE chats ($CHATS_4, PRIMARY KEY(chatId))")
        exec("CREATE TABLE messages ($MESSAGES_4, PRIMARY KEY(messageId))")
        exec(MESSAGE_INDEX)
    }

    private fun fill() {
        exec("INSERT INTO downloaded_models VALUES ('a/b', 'a', 'gguf', 'text-generation', '/models/a', 5)")
        exec("INSERT INTO model_files (modelId, fileName, status, sizeBytes, localPath, error, isImported) VALUES ('a/b', 'm.gguf', 'DOWNLOADED', 42, '/models/a', NULL, 1)")
        exec("INSERT INTO chats (chatId, title, modelId, createdAt, updatedAt, isArchived, backend, temperature, topK, topP, maxContextTokens, systemInstruction, compactedSummary, compactedUpToCreatedAt, compactionCount, webSearchEnabled) " +
            "VALUES ('c1', 'வணக்கம் ''hi''', 'a/b', 1, 2, 0, 'GPU', 0.3, 12, 0.5, 4096, 'Be kind', 'short', 7, 3, 1)")
        exec("INSERT INTO messages (messageId, chatId, role, content, tokenCount, createdAt, isComplete, completedAt, imagePath) VALUES ('m1', 'c1', 'USER', 'line 1' || char(10) || 'line 2', 4, 10, 1, NULL, '/photo.jpg')")
        exec("INSERT INTO messages (messageId, chatId, role, content, tokenCount, createdAt, isComplete, completedAt, imagePath) VALUES ('m2', 'c1', 'ASSISTANT', 'answer', 9, 11, 1, 12, NULL)")
    }

    /** Every value of the first release's columns, which all later versions still have. */
    private fun rows(): Map<String, List<String>> = mapOf(
        "downloaded_models" to "modelId, author, libraryName, pipelineTag, localPath, downloadedAt",
        "model_files" to "modelId, fileName, status, sizeBytes, localPath, error, isImported",
        "chats" to "chatId, title, modelId, createdAt, updatedAt, isArchived, backend, temperature, topK, topP, maxContextTokens, systemInstruction, compactedSummary, compactedUpToCreatedAt, compactionCount, webSearchEnabled",
        "messages" to "messageId, chatId, role, content, tokenCount, createdAt, isComplete, completedAt, imagePath",
    ).mapValues { (table, columns) -> list("SELECT $columns FROM $table ORDER BY 1").also { assertTrue("$table has rows", it.isNotEmpty()) } }

    // ---- Running it ----

    private fun fresh() {
        for (table in list("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'")) exec("DROP TABLE `$table`")
    }

    private fun migrate(from: Int, to: Int) {
        var version = from
        while (version < to) {
            val step = Migrations.ALL.single { it.startVersion == version }
            step.migrate(android)
            version = step.endVersion
        }
        assertEquals(to, version)
    }

    private fun assertRoomAccepts(what: String) {
        val result = room.onValidateSchema(JdbcConnection(sql))
        assertTrue("$what: ${result.expectedFoundMsg}", result.isValid)
    }

    private fun exec(statement: String) { sql.createStatement().use { it.executeUpdate(statement) } }

    private fun list(query: String): List<String> = sql.createStatement().use { statement ->
        val row = statement.executeQuery(query)
        buildList { while (row.next()) add((1..row.metaData.columnCount).joinToString("|") { row.getString(it) ?: "null" }) }
    }

    /** What a migration sees: its SQL goes to the real database. */
    private val android: SupportSQLiteDatabase = mockk {
        every { execSQL(any()) } answers { exec(firstArg<String>()) }
        every { query(any<String>()) } answers {
            val names = list("SELECT name FROM pragma_table_info('${firstArg<String>().substringAfter('(').substringBefore(')')}')").iterator()
            mockk<Cursor> {
                every { getColumnIndexOrThrow("name") } returns 1
                every { moveToNext() } answers { names.hasNext() }
                every { getString(1) } answers { names.next() }
                every { close() } returns Unit
            }
        }
    }

    private companion object {
        const val CHATS_4 = "chatId TEXT NOT NULL, title TEXT NOT NULL, modelId TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, isArchived INTEGER NOT NULL, " +
            "backend TEXT NOT NULL, temperature REAL NOT NULL, topK INTEGER NOT NULL, topP REAL NOT NULL, maxContextTokens INTEGER NOT NULL, systemInstruction TEXT NOT NULL"
        const val MESSAGES_4 = "messageId TEXT NOT NULL, chatId TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, tokenCount INTEGER NOT NULL, createdAt INTEGER NOT NULL, isComplete INTEGER NOT NULL, completedAt INTEGER"
        const val MESSAGE_INDEX = "CREATE INDEX index_messages_chatId_createdAt ON messages (chatId, createdAt)"
    }
}

/** Lets Room's schema check read a database on the computer. */
internal class JdbcConnection(private val sql: Connection) : SQLiteConnection {
    override fun prepare(sql: String): SQLiteStatement = JdbcStatement(this.sql.prepareStatement(sql))
    override fun close() = Unit
}

private class JdbcStatement(private val statement: PreparedStatement) : SQLiteStatement {
    /** Column names are known only once the query has run. */
    private var result: ResultSet? = null
    private val row: ResultSet get() = result ?: statement.executeQuery().also { result = it }

    override fun step(): Boolean = row.next()
    override fun getText(index: Int): String = row.getString(index + 1)
    override fun getLong(index: Int): Long = row.getLong(index + 1)
    override fun getDouble(index: Int): Double = row.getDouble(index + 1)
    override fun getBlob(index: Int): ByteArray = row.getBytes(index + 1)
    override fun isNull(index: Int): Boolean = row.getObject(index + 1) == null
    override fun getColumnCount(): Int = row.metaData.columnCount
    override fun getColumnName(index: Int): String = row.metaData.getColumnName(index + 1)
    override fun getColumnType(index: Int): Int = error("not needed")
    override fun bindText(index: Int, value: String) = statement.setString(index, value)
    override fun bindLong(index: Int, value: Long) = statement.setLong(index, value)
    override fun bindDouble(index: Int, value: Double) = statement.setDouble(index, value)
    override fun bindBlob(index: Int, value: ByteArray) = statement.setBytes(index, value)
    override fun bindNull(index: Int) = statement.setNull(index, Types.NULL)
    override fun reset() { result = null }
    override fun clearBindings() = statement.clearParameters()
    override fun close() = statement.close()
}
