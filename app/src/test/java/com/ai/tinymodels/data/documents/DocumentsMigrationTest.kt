package com.ai.tinymodels.data.documents

import androidx.room.RoomOpenDelegate
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ai.tinymodels.core.database.JdbcConnection
import io.mockk.every
import io.mockk.mockk
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the real step on a real SQLite database and lets Room check the result. */
class DocumentsMigrationTest {
    @Test fun `version 1 keeps its library and gets files per prompt`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { sql ->
            fun exec(statement: String) = sql.createStatement().use { it.executeUpdate(statement) }
            exec("CREATE TABLE documents (id TEXT NOT NULL, name TEXT NOT NULL, format TEXT NOT NULL, bytes INTEGER NOT NULL, passages INTEGER NOT NULL, contentHash TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(id))")
            exec("CREATE UNIQUE INDEX index_documents_contentHash ON documents (contentHash)")
            exec("CREATE TABLE document_passages (documentId TEXT NOT NULL, position INTEGER NOT NULL, place TEXT, text TEXT NOT NULL, vector BLOB, PRIMARY KEY(documentId, position), FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            exec("CREATE TABLE chat_documents (chatId TEXT NOT NULL, documentId TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(chatId, documentId), FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
            exec("CREATE INDEX index_chat_documents_documentId ON chat_documents (documentId)")
            exec("INSERT INTO documents VALUES ('d', 'Lease.pdf', 'pdf', 9, 1, 'h', 1)")
            exec("INSERT INTO chat_documents VALUES ('c', 'd', 2)")

            DocumentsDatabase.MIGRATION_1_2.migrate(mockk<SupportSQLiteDatabase> { every { execSQL(any()) } answers { exec(firstArg<String>()) } })

            val room = DocumentsDatabase_Impl::class.java.getDeclaredMethod("createOpenDelegate").apply { isAccessible = true }
                .invoke(DocumentsDatabase_Impl()) as RoomOpenDelegate
            assertEquals(2, room.version)
            val result = room.onValidateSchema(JdbcConnection(sql))
            assertTrue(result.expectedFoundMsg, result.isValid)
            sql.createStatement().use { it.executeQuery("SELECT documentId FROM chat_documents").run { next(); assertEquals("d", getString(1)) } }
        }
    }
}
