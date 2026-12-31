package com.ai.tinymodels.data.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.inference.embedding.EmbedderHost
import com.ai.tinymodels.data.addons.AddOn
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.addons.AddOnStore
import com.ai.tinymodels.domain.documents.DocumentFormat
import com.ai.tinymodels.domain.documents.DocumentProblem
import com.ai.tinymodels.domain.documents.Evidence
import com.ai.tinymodels.domain.documents.Passages
import com.ai.tinymodels.domain.documents.SearchableDocument
import com.ai.tinymodels.domain.documents.UnreadableDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A document as the screens show it. */
data class LibraryDocument(
    val id: String, val name: String, val format: DocumentFormat, val bytes: Long, val passages: Int,
    /** Passages that can be found by meaning, not only by their words. */
    val understood: Int, val createdAt: Long
) {
    val fullyUnderstood: Boolean get() = understood >= passages
}

data class PassageView(val name: String, val position: Int, val place: String?, val text: String)

/** Everything about documents: reading files, searching them, and which chat uses which. */
@Singleton
class DocumentLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DocumentDao,
    private val embedder: EmbedderHost,
    private val addOns: AddOnStore,
    private val dispatchers: DispatcherProvider
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val indexing = Mutex()

    /** The last searched set, so a conversation does not read its documents again for every question. */
    @Volatile private var loaded: Pair<Any, List<SearchableDocument>>? = null

    val documents: Flow<List<LibraryDocument>> = dao.observeAll().map { rows -> rows.mapNotNull(::shown) }
    val searchModel: Flow<AddOnState> = addOns.observe(AddOn.DOCUMENT_SEARCH)

    init {
        scope.launch { searchModel.collect { if (it == AddOnState.Ready) understandAll() } }
    }

    fun forChat(chatId: String): Flow<List<LibraryDocument>> = dao.observeForChat(chatId).map { rows -> rows.mapNotNull(::shown) }

    suspend fun attach(chatId: String, documentId: String) = dao.attach(ChatDocumentEntity(chatId, documentId, System.currentTimeMillis()))
    suspend fun detach(chatId: String, documentId: String) = dao.detach(chatId, documentId)

    /** The files each prompt of a chat was sent with. */
    fun sentFiles(chatId: String): Flow<Map<String, List<String>>> =
        dao.observeLinks(chatId).map { links -> links.groupBy({ it.messageId }, { it.documentId }) }

    suspend fun idsForMessage(messageId: String): List<String> = dao.idsForMessage(messageId)
    suspend fun sent(chatId: String, messageId: String, ids: List<String>) = dao.send(chatId, messageId, ids, System.currentTimeMillis())
    suspend fun edited(chatId: String, messageId: String, ids: List<String>, removed: List<String>) =
        dao.edit(chatId, messageId, ids, removed, System.currentTimeMillis())
    suspend fun copied(from: String, to: String, messages: Map<String, String>, promptId: String, ids: List<String>) =
        dao.copy(from, to, messages, promptId, ids, System.currentTimeMillis())

    suspend fun delete(documentId: String) {
        dao.delete(documentId)
        loaded = null
    }

    suspend fun deleteAll() {
        dao.deleteAll()
        loaded = null
    }

    suspend fun count(): Int = dao.count()

    suspend fun downloadSearchModel() = addOns.download(AddOn.DOCUMENT_SEARCH)
    suspend fun discardSearchModel() = addOns.discard(AddOn.DOCUMENT_SEARCH)
    fun cancelSearchModel() = addOns.cancel(AddOn.DOCUMENT_SEARCH)

    /** Keeps the search model in memory while [owner]'s screen is open, so questions start at once. */
    suspend fun keepReady(owner: Any) = embedder.retain(owner)
    fun release(owner: Any) {
        scope.launch { embedder.release(owner) }
    }

    /**
     * Reads a picked file and saves its text. The file itself is not kept. Returns the id; a file
     * that was added before gives the same one.
     */
    suspend fun add(uri: Uri): String = withContext(dispatchers.io) {
        val (name, size) = describe(uri)
        save(name, context.contentResolver.getType(uri), size) {
            context.contentResolver.openInputStream(uri) ?: throw IOException("The file could not be opened")
        }
    }

    /** The same for a file the app has, such as a downloaded paper. */
    suspend fun add(file: File, name: String): String = withContext(dispatchers.io) { save(name, null, file.length(), file::inputStream) }

    suspend fun addText(name: String, text: String): String = withContext(dispatchers.io) {
        val bytes = text.toByteArray()
        save(name, null, bytes.size.toLong(), bytes::inputStream)
    }

    private suspend fun save(name: String, type: String?, size: Long, open: () -> InputStream): String {
        val format = DocumentFormat.of(name, type) ?: throw UnreadableDocument(
            if (DocumentFormat.isOldOffice(name)) DocumentProblem.OLD_OFFICE else DocumentProblem.UNSUPPORTED
        )
        if (size > MAX_FILE_BYTES) throw UnreadableDocument(DocumentProblem.TOO_LARGE)
        val folder = File(context.cacheDir, "documents").apply { mkdirs() }
        if (folder.usableSpace < maxOf(size, 0) * 2 + SPARE_BYTES) throw UnreadableDocument(DocumentProblem.NO_SPACE)
        val copy = File(folder, UUID.randomUUID().toString())
        try {
            val hash = copy(open(), copy)
            dao.idByHash(hash)?.let { return it }
            val sections = DocumentReaders.read(format, copy, PdfText(context)::read)
            val passages = Passages.split(sections)
            val document = DocumentEntity(
                UUID.randomUUID().toString(), name, format.key, copy.length(), passages.size, hash, System.currentTimeMillis()
            )
            dao.save(document, passages.map { PassageEntity(document.id, it.position, it.place, it.text) })
            scope.launch { understandAll() }
            return document.id
        } catch (failure: UnreadableDocument) {
            throw failure
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: OutOfMemoryError) {
            throw UnreadableDocument(DocumentProblem.TOO_LARGE, failure)
        } catch (failure: Exception) {
            TinyLog.w(TAG, "Document not readable: ${failure.javaClass.simpleName}")
            throw UnreadableDocument(DocumentProblem.FAILED, failure)
        } finally {
            copy.delete()
        }
    }

    /** What the model should read to answer [question], or null when this chat has no documents. */
    suspend fun evidence(documentIds: List<String>, question: String, previous: String?, budget: Int): Evidence? =
        withContext(dispatchers.default) {
            val documents = load(documentIds).ifEmpty { return@withContext null }
            val text = Evidence.searchText(question, previous)
            val vector = try {
                embedder.question(text)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // Finding by words still works.
                TinyLog.w(TAG, "Search model failed: ${failure.message}")
                null
            }
            Evidence.choose(text, vector, documents, budget)
        }

    suspend fun idsForChat(chatId: String): List<String> = dao.idsForChat(chatId)

    /** A cited passage with its neighbours, for reading it in place. */
    suspend fun around(documentId: String, position: Int): List<PassageView> {
        val name = dao.find(listOf(documentId)).firstOrNull()?.name ?: return emptyList()
        return dao.passages(documentId, position - 1, position + 1).map { PassageView(name, it.position, it.place, it.text) }
    }

    /** Gives every passage its vector. Safe to stop at any time: it goes on where it left off. */
    private suspend fun understandAll() {
        if (!addOns.installed(AddOn.DOCUMENT_SEARCH) || !indexing.tryLock()) return
        try {
            embedder.retain(indexing)
            while (true) {
                val batch = dao.withoutVector(BATCH).ifEmpty { break }
                val vectors = embedder.passages(batch.map(::readable)) ?: break
                dao.saveVectors(batch.zip(vectors.map(::bytes)))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            TinyLog.w(TAG, "Could not prepare documents for search: ${failure.message}")
        } finally {
            embedder.release(indexing)
            indexing.unlock()
        }
        // A file added in the last moment of the loop above.
        if (addOns.installed(AddOn.DOCUMENT_SEARCH) && dao.withoutVector(1).isNotEmpty() && lastFailures++ < 2) understandAll()
        else lastFailures = 0
    }

    private var lastFailures = 0

    /** The heading a passage stands under often says what it is about. */
    private fun readable(passage: PassageEntity): String {
        val title = passage.place?.takeIf { it.startsWith("part:") || it.startsWith("sheet:") }?.substringAfter(':')
        return if (title == null) passage.text else "$title\n${passage.text}"
    }

    private suspend fun load(ids: List<String>): List<SearchableDocument> {
        if (ids.isEmpty()) return emptyList()
        val rows = dao.observeAll().first().filter { it.id in ids }.sortedBy { ids.indexOf(it.id) }
        val key = rows.map { it.id to it.vectors }
        loaded?.takeIf { it.first == key }?.let { return it.second }
        return rows.map { row ->
            SearchableDocument(row.id, row.name, dao.passages(row.id).map {
                SearchableDocument.Part(it.position, it.place, it.text, it.vector?.let(::floats))
            })
        }.also { loaded = key to it }
    }

    private fun shown(row: DocumentRow): LibraryDocument? = DocumentFormat.from(row.format)?.let {
        LibraryDocument(row.id, row.name, it, row.bytes, row.passages, row.vectors, row.createdAt)
    }

    private fun describe(uri: Uri): Pair<String, Long> {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { row ->
            if (row.moveToFirst()) {
                val name = row.getString(0)?.takeIf(String::isNotBlank)
                if (name != null) return name.take(200) to if (row.isNull(1)) -1L else row.getLong(1)
            }
        }
        return (uri.lastPathSegment?.substringAfterLast('/') ?: "document") to -1L
    }

    private fun copy(source: InputStream, target: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(source, digest).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(1 shl 16)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_FILE_BYTES) throw UnreadableDocument(DocumentProblem.TOO_LARGE)
                    output.write(buffer, 0, read)
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun bytes(vector: FloatArray): ByteArray =
        ByteBuffer.allocate(vector.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply { asFloatBuffer().put(vector) }.array()

    private fun floats(bytes: ByteArray): FloatArray = FloatArray(bytes.size / Float.SIZE_BYTES).also {
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it)
    }

    private companion object {
        const val TAG = "Documents"
        const val BATCH = 8
        const val MAX_FILE_BYTES = 100L * 1024 * 1024
        const val SPARE_BYTES = 50L * 1024 * 1024
    }
}
