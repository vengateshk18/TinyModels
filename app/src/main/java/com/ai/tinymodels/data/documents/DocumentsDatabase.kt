package com.ai.tinymodels.data.documents

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "documents", indices = [Index("contentHash", unique = true)])
data class DocumentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val format: String,
    val bytes: Long,
    val passages: Int,
    val contentHash: String,
    val createdAt: Long
)

@Entity(
    tableName = "document_passages", primaryKeys = ["documentId", "position"],
    foreignKeys = [ForeignKey(DocumentEntity::class, ["id"], ["documentId"], onDelete = ForeignKey.CASCADE)]
)
class PassageEntity(
    val documentId: String,
    val position: Int,
    val place: String?,
    val text: String,
    /** Little-endian floats of length one; null until the search model has read the passage. */
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val vector: ByteArray? = null
)

@Entity(
    tableName = "chat_documents", primaryKeys = ["chatId", "documentId"], indices = [Index("documentId")],
    foreignKeys = [ForeignKey(DocumentEntity::class, ["id"], ["documentId"], onDelete = ForeignKey.CASCADE)]
)
data class ChatDocumentEntity(val chatId: String, val documentId: String, val addedAt: Long)

/** [vectors] is how many passages can already be found by meaning. */
data class DocumentRow(
    val id: String, val name: String, val format: String, val bytes: Long, val passages: Int, val createdAt: Long, val vectors: Int
)

@Dao
interface DocumentDao {
    @Query("$ROWS ORDER BY d.createdAt DESC")
    fun observeAll(): Flow<List<DocumentRow>>

    @Query("$ROWS JOIN chat_documents c ON c.documentId = d.id WHERE c.chatId = :chatId ORDER BY c.addedAt")
    fun observeForChat(chatId: String): Flow<List<DocumentRow>>

    @Query("SELECT documentId FROM chat_documents WHERE chatId = :chatId ORDER BY addedAt")
    suspend fun idsForChat(chatId: String): List<String>

    @Query("SELECT * FROM documents WHERE id IN (:ids)")
    suspend fun find(ids: List<String>): List<DocumentEntity>

    @Query("SELECT id FROM documents WHERE contentHash = :hash")
    suspend fun idByHash(hash: String): String?

    @Query("SELECT * FROM document_passages WHERE documentId = :id ORDER BY position")
    suspend fun passages(id: String): List<PassageEntity>

    @Query("SELECT * FROM document_passages WHERE documentId = :id AND position BETWEEN :from AND :to ORDER BY position")
    suspend fun passages(id: String, from: Int, to: Int): List<PassageEntity>

    @Query("SELECT * FROM document_passages WHERE vector IS NULL ORDER BY documentId, position LIMIT :limit")
    suspend fun withoutVector(limit: Int): List<PassageEntity>

    @Query("UPDATE document_passages SET vector = :vector WHERE documentId = :id AND position = :position")
    suspend fun saveVector(id: String, position: Int, vector: ByteArray)

    @Insert suspend fun insert(document: DocumentEntity)
    @Insert suspend fun insert(passages: List<PassageEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun attach(link: ChatDocumentEntity)

    @Query("DELETE FROM chat_documents WHERE chatId = :chatId AND documentId = :documentId")
    suspend fun detach(chatId: String, documentId: String)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM documents")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM documents")
    suspend fun count(): Int

    @Transaction
    suspend fun save(document: DocumentEntity, passages: List<PassageEntity>) {
        insert(document)
        passages.chunked(200).forEach { insert(it) }
    }

    @Transaction
    suspend fun saveVectors(items: List<Pair<PassageEntity, ByteArray>>) =
        items.forEach { (passage, vector) -> saveVector(passage.documentId, passage.position, vector) }

    private companion object {
        const val ROWS = "SELECT d.id, d.name, d.format, d.bytes, d.passages, d.createdAt, " +
            "(SELECT COUNT(*) FROM document_passages p WHERE p.documentId = d.id AND p.vector IS NOT NULL) AS vectors FROM documents d"
    }
}

/** Separate from chats, so a problem with a document can never touch a conversation. */
@Database(entities = [DocumentEntity::class, PassageEntity::class, ChatDocumentEntity::class], version = 1, exportSchema = false)
abstract class DocumentsDatabase : RoomDatabase() {
    abstract fun documents(): DocumentDao

    companion object {
        const val NAME = "tiny_documents.db"
    }
}
