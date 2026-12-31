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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

/** A file that was sent with a prompt. [chatId] finds all of a chat at once. */
@Entity(
    tableName = "message_documents", primaryKeys = ["messageId", "documentId"], indices = [Index("documentId"), Index("chatId")],
    foreignKeys = [ForeignKey(DocumentEntity::class, ["id"], ["documentId"], onDelete = ForeignKey.CASCADE)]
)
data class MessageDocumentEntity(val messageId: String, val documentId: String, val chatId: String, val position: Int)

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

    @Query("SELECT * FROM message_documents WHERE chatId = :chatId ORDER BY position")
    fun observeLinks(chatId: String): Flow<List<MessageDocumentEntity>>

    @Query("SELECT * FROM message_documents WHERE chatId = :chatId ORDER BY position")
    suspend fun links(chatId: String): List<MessageDocumentEntity>

    @Query("SELECT documentId FROM message_documents WHERE messageId = :messageId ORDER BY position")
    suspend fun idsForMessage(messageId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun link(links: List<MessageDocumentEntity>)

    @Query("DELETE FROM message_documents WHERE messageId IN (:messageIds)")
    suspend fun unlink(messageIds: List<String>)

    /** Saves which files went with a prompt. The chat answers from them from now on. */
    @Transaction
    suspend fun send(chatId: String, messageId: String, ids: List<String>, now: Long) {
        if (ids.isEmpty()) return
        // A file can be deleted from the library while the prompt is on its way.
        val there = find(ids).mapTo(mutableSetOf()) { it.id }
        val sent = ids.distinct().filter { it in there }
        link(sent.mapIndexed { index, id -> MessageDocumentEntity(messageId, id, chatId, index) })
        sent.forEachIndexed { index, id -> attach(ChatDocumentEntity(chatId, id, now + index)) }
    }

    /** The prompt gets other files, and the [removed] messages are gone. What only they used is forgotten. */
    @Transaction
    suspend fun edit(chatId: String, messageId: String, ids: List<String>, removed: List<String>, now: Long) {
        val changed = removed + messageId
        val before = links(chatId).filter { it.messageId in changed }.map { it.documentId }
        unlink(changed)
        val kept = links(chatId).mapTo(mutableSetOf()) { it.documentId } + ids
        before.filter { it !in kept }.distinct().forEach { detach(chatId, it) }
        send(chatId, messageId, ids, now)
    }

    /** [messages] leads from each copied message to its copy; [promptId] is the changed prompt in the new chat. */
    @Transaction
    suspend fun copy(from: String, to: String, messages: Map<String, String>, promptId: String, ids: List<String>, now: Long) {
        val links = links(from)
        val earlier = links.filter { it.messageId in messages }
        link(earlier.map { it.copy(messageId = messages.getValue(it.messageId), chatId = to) })
        // Keep what was added without a prompt, leave out what only later prompts used.
        val later = links.map { it.documentId } - earlier.map { it.documentId }.toSet()
        idsForChat(from).filter { it !in later }.forEachIndexed { index, id -> attach(ChatDocumentEntity(to, id, now + index)) }
        send(to, promptId, ids, now + links.size + 1)
    }

    private companion object {
        const val ROWS = "SELECT d.id, d.name, d.format, d.bytes, d.passages, d.createdAt, " +
            "(SELECT COUNT(*) FROM document_passages p WHERE p.documentId = d.id AND p.vector IS NOT NULL) AS vectors FROM documents d"
    }
}

/** Separate from chats, so a problem with a document can never touch a conversation. */
@Database(entities = [DocumentEntity::class, PassageEntity::class, ChatDocumentEntity::class, MessageDocumentEntity::class], version = 2, exportSchema = false)
abstract class DocumentsDatabase : RoomDatabase() {
    abstract fun documents(): DocumentDao

    companion object {
        const val NAME = "tiny_documents.db"

        /** Files belong to the prompt they were sent with. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `message_documents` (`messageId` TEXT NOT NULL, `documentId` TEXT NOT NULL, `chatId` TEXT NOT NULL, " +
                        "`position` INTEGER NOT NULL, PRIMARY KEY(`messageId`, `documentId`), " +
                        "FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_message_documents_documentId` ON `message_documents` (`documentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_message_documents_chatId` ON `message_documents` (`chatId`)")
            }
        }
    }
}
