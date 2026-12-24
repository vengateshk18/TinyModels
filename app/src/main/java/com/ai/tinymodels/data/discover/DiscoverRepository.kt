package com.ai.tinymodels.data.discover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.AtomicFile
import android.util.LruCache
import com.ai.tinymodels.core.common.DispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONException

internal interface DiscoverSource {
    suspend fun cached(feed: DiscoverFeed): DiscoverPage?
    suspend fun fetch(feed: DiscoverFeed, page: Int): DiscoverPage
    suspend fun fetchPapers(edition: PaperEdition, page: Int): DiscoverPage
    suspend fun cachedPapers(edition: PaperEdition): DiscoverPage?
    suspend fun savePapers(edition: PaperEdition, page: DiscoverPage)
    suspend fun save(feed: DiscoverFeed, page: DiscoverPage)
    suspend fun find(feed: DiscoverFeed, id: String?): DiscoverEntry?
    suspend fun blogArchive(useNetwork: Boolean): List<DiscoverEntry>
    suspend fun search(query: String): List<DiscoverEntry>
    suspend fun paper(id: String, thumbnail: String, online: Boolean): PaperResources?
    suspend fun article(entry: DiscoverEntry, useNetwork: Boolean): DiscoverArticle?
    suspend fun relatedModels(paperId: String, useNetwork: Boolean): List<String>
    suspend fun thumbnail(entry: DiscoverEntry, online: Boolean, target: Int): Bitmap?
    /** The full article for offline reading; fetched and cached when [useNetwork] allows it. */
    suspend fun articleBlocks(entry: DiscoverEntry, useNetwork: Boolean): List<ArticleBlock>? = null
    /** True when the full article text is stored on this device. */
    suspend fun hasOfflineArticle(id: String): Boolean = false
}

internal class DiscoverHttpFailure(val status: Int) : IOException("Hugging Face returned HTTP $status")

@Singleton
internal class DiscoverRepository @Inject constructor(
    @ApplicationContext context: Context,
    client: OkHttpClient,
    private val dispatchers: DispatcherProvider
) : DiscoverSource {
    private val cache = File(context.cacheDir, "discover")
    private val artwork = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val imageLocks = Array(8) { Mutex() }
    private val memory = ConcurrentHashMap<DiscoverFeed, DiscoverPage>()
    private val archiveLock = Mutex()
    private var archive: List<DiscoverEntry>? = null
    @Volatile private var activePaperEdition: DiscoverPage? = null
    private val paperPreviews = LruCache<String, DiscoverEntry>(100)
    private val searchEntries = ConcurrentHashMap<String, DiscoverEntry>()
    private val transport = client.newBuilder().followRedirects(false).build()

    /** Coordinate with the same locks as archive refreshes and AtomicFile readers/writers. */
    suspend fun clearCache(removeFiles: (File) -> Unit) = archiveLock.withLock {
        synchronized(this) {
            memory.clear()
            archive = null
            activePaperEdition = null
            paperPreviews.evictAll()
            searchEntries.clear()
            artwork.evictAll()
            removeFiles(cache)
        }
    }

    override suspend fun cached(feed: DiscoverFeed): DiscoverPage? = withContext(dispatchers.io) {
        memory[feed] ?: readPage(feed.name)
    }

    override suspend fun cachedPapers(edition: PaperEdition): DiscoverPage? = withContext(dispatchers.io) {
        if (edition == PaperEdition.Latest) cached(DiscoverFeed.PAPERS)
        else readPage("edition-${edition.key}").also { activePaperEdition = it }
    }

    private fun readPage(key: String): DiscoverPage? = read(key)?.let { text ->
        runCatching {
            val cached = JSONObject(text)
            val entries = cached.getJSONArray("entries")
            DiscoverPage((0 until entries.length()).map { i ->
                val entry = entries.getJSONObject(i)
                DiscoverEntry(
                    id = entry.getString("id"),
                    title = entry.getString("title"),
                    date = entry.getString("date"),
                    summary = entry.getString("summary"),
                    authors = entry.getString("authors"),
                    thumbnail = entry.optString("thumbnail"),
                    takeaway = entry.optString("takeaway"),
                    takeawayModel = entry.optString("takeawayModel"),
                    upvotes = entry.optInt("upvotes", -1).takeIf { it >= 0 },
                    projectPage = DiscoverFeeds.httpsLink(entry.optString("projectPage")),
                    githubRepo = DiscoverFeeds.httpsLink(entry.optString("githubRepo")),
                    tags = entry.optJSONArray("tags")?.let { tags -> (0 until tags.length()).map(tags::getString) }.orEmpty(),
                    community = entry.optBoolean("community"),
                    changelog = entry.optBoolean("changelog"),
                    organization = entry.optString("organization"),
                    submittedAt = entry.optString("submittedAt"),
                    comments = entry.optInt("comments", -1).takeIf { it >= 0 },
                    githubStars = entry.optInt("githubStars", -1).takeIf { it >= 0 },
                    hasMedia = entry.optBoolean("hasMedia"),
                    readingMinutes = entry.optInt("readingMinutes", -1).takeIf { it > 0 }
                )
            }, cached.optInt("next", -1).takeIf { it >= 0 }, cached.optLong("updatedAt"))
        }.getOrNull()
    }

    override suspend fun fetch(feed: DiscoverFeed, page: Int): DiscoverPage = withContext(dispatchers.io) {
        when (feed) {
            DiscoverFeed.BLOG -> fetchBlog(page)
            DiscoverFeed.PAPERS -> fetchPapers(PaperEdition.Latest, page)
        }
    }

    override suspend fun fetchPapers(edition: PaperEdition, page: Int): DiscoverPage = withContext(dispatchers.io) {
        val result = DiscoverFeeds.papers(get("$BASE/api/daily_papers?${edition.query(page, PAGE_SIZE)}"),
            page, PAGE_SIZE, prioritizeOnDevice = edition == PaperEdition.Latest)
        for (entry in result.entries) {
            paperPreviews.put(entry.id, paperPreviews.get(entry.id)?.mergeWith(entry) ?: entry)
        }
        result
    }

    private suspend fun fetchBlog(page: Int): DiscoverPage {
        try {
            return DiscoverBlog.page(get("$BASE/api/blog?p=$page"))
        } catch (failure: IOException) {
            if (page != 0 || failure is DiscoverHttpFailure && failure.status == 429) throw failure
        } catch (failure: JSONException) {
            if (page != 0) throw failure
        } catch (failure: IllegalArgumentException) {
            if (page != 0) throw failure
        }
        val feed = DiscoverPage(blogArchive(useNetwork = true))
        val byId = cached(DiscoverFeed.BLOG)?.entries.orEmpty().associateBy(DiscoverEntry::id)
        return feed.copy(entries = feed.entries.map { entry -> byId[entry.id]?.let { saved ->
            saved.mergeWith(entry).copy(community = saved.community, changelog = saved.changelog)
        } ?: entry })
    }

    override suspend fun save(feed: DiscoverFeed, page: DiscoverPage) = withContext(dispatchers.io) {
        memory[feed] = page
        writePage(feed.name, page)
    }

    override suspend fun savePapers(edition: PaperEdition, page: DiscoverPage): Unit = withContext(dispatchers.io) {
        if (edition == PaperEdition.Latest) {
            save(DiscoverFeed.PAPERS, page)
        } else {
            activePaperEdition = page
            writePage("edition-${edition.key}", page)
            cache.listFiles { file -> file.isFile && file.name.startsWith("edition-") && !file.name.endsWith(".new") }
                ?.sortedByDescending(File::lastModified)?.drop(12)?.forEach { it.delete() }
        }
    }

    private fun writePage(key: String, page: DiscoverPage) {
        val entries = JSONArray()
        page.entries.forEach {
            entries.put(JSONObject().put("id", it.id).put("title", it.title).put("date", it.date)
                .put("summary", it.summary).put("authors", it.authors).put("thumbnail", it.thumbnail)
                .put("takeaway", it.takeaway).put("takeawayModel", it.takeawayModel)
                .put("upvotes", it.upvotes).put("projectPage", it.projectPage).put("githubRepo", it.githubRepo)
                .put("tags", JSONArray(it.tags)).put("community", it.community).put("changelog", it.changelog)
                .put("organization", it.organization).put("submittedAt", it.submittedAt)
                .put("comments", it.comments).put("githubStars", it.githubStars).put("hasMedia", it.hasMedia)
                .put("readingMinutes", it.readingMinutes))
        }
        write(key, JSONObject().put("entries", entries).put("next", page.next ?: -1).put("updatedAt", page.updatedAt).toString())
    }

    override suspend fun find(feed: DiscoverFeed, id: String?): DiscoverEntry? {
        if (id == null) return null
        val cached = cached(feed)?.entries?.firstOrNull { it.id == id }
        if (feed == DiscoverFeed.BLOG) return cached ?: blogArchive(useNetwork = false).firstOrNull { it.id == id }
        val preview = activePaperEdition?.entries?.firstOrNull { it.id == id }
            ?: paperPreviews.get(id) ?: searchEntries[id]
        return if (preview != null) cached?.mergeWith(preview) ?: preview else cached
    }

    override suspend fun blogArchive(useNetwork: Boolean): List<DiscoverEntry> = withContext(dispatchers.io) {
        archiveLock.withLock {
            val key = "blog-archive.xml"
            val cached = archive ?: read(key)?.let { raw ->
                runCatching { DiscoverFeeds.blog(raw).entries }.getOrNull()
            }
            if (!useNetwork || (cached != null &&
                    System.currentTimeMillis() - File(cache, key).lastModified() < RELATED_MODELS_TTL)) {
                if (cached != null) archive = cached
                return@withLock cached.orEmpty()
            }
            try {
                val raw = get("$BASE/blog/feed.xml")
                val entries = DiscoverFeeds.blog(raw).entries
                archive = entries
                try { write(key, raw) } catch (_: IOException) { /* Search can use the in-memory index. */ }
                entries
            } catch (failure: IOException) {
                cached ?: throw failure
            }
        }
    }

    override suspend fun search(query: String): List<DiscoverEntry> = withContext(dispatchers.io) {
        val url = "$BASE/api/papers/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query.take(250))
            .addQueryParameter("limit", "40")
            .build()
        DiscoverFeeds.papers(get(url.toString()), 0, 40, prioritizeOnDevice = false).entries.also { entries ->
            entries.forEach { searchEntries[it.id] = it }
            if (searchEntries.size > 120) {
                val active = entries.mapTo(hashSetOf(), DiscoverEntry::id)
                searchEntries.keys.filterNot(active::contains).take(searchEntries.size - 120)
                    .forEach(searchEntries::remove)
            }
        }
    }

    override suspend fun paper(id: String, thumbnail: String, online: Boolean): PaperResources? = withContext(dispatchers.io) {
        if (!DiscoverFeeds.isPaperId(id)) return@withContext null
        val key = "paper-info-$id"
        val cached = read(key)
        val data = try {
            if (online && (cached == null || System.currentTimeMillis() - File(cache, key).lastModified() >= RELATED_MODELS_TTL)) {
                get("$BASE/api/papers/$id").also { body ->
                    try { write(key, body) } catch (_: IOException) { /* The current screen can still use the response. */ }
                }
            } else cached
        } catch (failure: IOException) {
            cached ?: throw failure
        }
        data?.let { DiscoverFeeds.paperResources(it, thumbnail) }
    }

    override suspend fun article(entry: DiscoverEntry, useNetwork: Boolean): DiscoverArticle? = withContext(dispatchers.io) {
        if (DiscoverFeeds.blogId("/blog/${entry.id}") != entry.id) return@withContext null
        val key = "blog-details-${cacheId(entry.id)}"
        val cached = read(key)?.let { text ->
            runCatching {
                val article = JSONObject(text)
                DiscoverArticle(article.getString("preview"), article.optString("thumbnail"),
                    article.optString("authors"), article.optInt("upvotes", -1).takeIf { it >= 0 }, article.optString("title"),
                    article.optInt("readingMinutes", -1).takeIf { it > 0 })
            }.getOrNull()
        }
        if (cached != null) return@withContext cached
        val legacy = read("blog-${cacheId(entry.id)}")?.takeIf(String::isNotBlank)?.let { DiscoverArticle(it) }
        if (!useNetwork) return@withContext legacy
        val article = try {
            val html = get(entry.url(DiscoverFeed.BLOG))
            storeBlocks(entry.id, html)
            DiscoverBlog.article(html)
        } catch (failure: IOException) {
            return@withContext legacy ?: throw failure
        }
        try {
            write(key, JSONObject().put("preview", article.preview).put("thumbnail", article.thumbnail)
                .put("authors", article.authors).put("upvotes", article.upvotes).put("title", article.title)
                .put("readingMinutes", article.readingMinutes).toString())
        } catch (_: IOException) {
            // Details are available for the current screen.
        }
        article
    }

    override suspend fun articleBlocks(entry: DiscoverEntry, useNetwork: Boolean): List<ArticleBlock>? =
        withContext(dispatchers.io) {
            if (DiscoverFeeds.blogId("/blog/${entry.id}") != entry.id) return@withContext null
            cachedBlocks(entry.id)?.let { return@withContext it }
            if (!useNetwork) return@withContext null
            storeBlocks(entry.id, get(entry.url(DiscoverFeed.BLOG))).takeIf { it.isNotEmpty() }
        }

    override suspend fun hasOfflineArticle(id: String): Boolean = withContext(dispatchers.io) {
        DiscoverFeeds.blogId("/blog/$id") == id && cachedBlocks(id) != null
    }

    private fun cachedBlocks(id: String): List<ArticleBlock>? =
        read("blog-body-${cacheId(id)}")?.let { runCatching { ArticleBlocks.decode(it) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }

    private fun storeBlocks(id: String, html: String): List<ArticleBlock> {
        val blocks = ArticleBlocks.parse(html)
        if (blocks.isNotEmpty()) {
            try {
                write("blog-body-${cacheId(id)}", ArticleBlocks.encode(blocks))
            } catch (_: IOException) {
                // The blocks are still available to the current screen.
            }
        }
        return blocks
    }

    private fun cacheId(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }

    override suspend fun relatedModels(paperId: String, useNetwork: Boolean): List<String> = withContext(dispatchers.io) {
        if (!DiscoverFeeds.isPaperId(paperId)) return@withContext emptyList()
        val key = "paper-$paperId"
        val cached = read(key)?.let { text ->
            runCatching {
                val items = JSONArray(text)
                (0 until items.length()).map(items::getString).filter(DiscoverFeeds::isRepoId)
            }.getOrNull()
        }
        if (!useNetwork) return@withContext cached.orEmpty()
        if (cached != null && System.currentTimeMillis() - File(cache, key).lastModified() < RELATED_MODELS_TTL) {
            return@withContext cached
        }
        val url = "$BASE/api/models".toHttpUrl().newBuilder()
            .addQueryParameter("filter", "arxiv:$paperId")
            .addQueryParameter("limit", "30")
            .addQueryParameter("full", "true")
            .build()
        try {
            DiscoverFeeds.compatibleModels(get(url.toString())).also { write(key, JSONArray(it).toString()) }
        } catch (failure: IOException) {
            cached ?: throw failure
        }
    }

    override suspend fun thumbnail(entry: DiscoverEntry, online: Boolean, target: Int): Bitmap? = withContext(dispatchers.io) {
        val paper = DiscoverFeeds.isPaperThumbnail(entry.thumbnail)
        if (!paper && DiscoverBlog.imageUrl(entry.thumbnail) == null) return@withContext null
        val key = "art-${cacheId(entry.thumbnail)}"
        val memoryKey = "$key-$target"
        val lock = imageLocks[Math.floorMod(key.hashCode(), imageLocks.size)]
        lock.withLock {
            artwork.get(memoryKey)?.let { return@withLock it }
            try {
                val cached = readBytes(key) ?: if (paper && DiscoverFeeds.isPaperId(entry.id)) {
                    readBytes("art-${entry.id}")
                } else null
                if (cached == null && !online) return@withLock null
                val bytes = cached ?: getBytes(entry.thumbnail, 1_500_000)
                val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                    val edge = maxOf(info.size.width, info.size.height)
                    decoder.setTargetSampleSize(((edge + target - 1) / target).coerceAtLeast(1))
                }
                if (cached == null) {
                    try { writeArtwork(key, bytes) } catch (_: IOException) { /* Bitmap remains in memory. */ }
                }
                artwork.put(memoryKey, bitmap)
                bitmap
            } catch (_: IOException) {
                null
            } catch (_: OutOfMemoryError) {
                artwork.evictAll()
                null
            }
        }
    }

    private suspend fun get(url: String): String = getBytes(url, MAX_BYTES).decodeToString()

    private suspend fun getBytes(url: String, limit: Long): ByteArray = suspendCancellableCoroutine { continuation ->
        val call = transport.newCall(Request.Builder().url(url).build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = response.use {
                    runCatching {
                        if (!response.isSuccessful) throw DiscoverHttpFailure(response.code)
                        val source = response.body?.source() ?: throw IOException("Hugging Face response is empty")
                        if (source.request(limit + 1)) throw IOException("Hugging Face response is too large")
                        source.readByteArray()
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }

    private fun read(key: String): String? = readBytes(key)?.decodeToString()

    @Synchronized private fun readBytes(key: String): ByteArray? = try {
        AtomicFile(File(cache, key)).readFully()
    } catch (_: IOException) {
        AtomicFile(File(cache, key)).delete()
        null
    }

    private fun write(key: String, text: String) = writeBytes(key, text.toByteArray())

    @Synchronized private fun writeArtwork(key: String, bytes: ByteArray) {
        writeBytes(key, bytes)
        cache.listFiles { file -> file.name.startsWith("art-") && !file.name.endsWith(".new") }
            ?.sortedByDescending(File::lastModified)?.drop(48)?.forEach { it.delete() }
    }

    @Synchronized private fun writeBytes(key: String, bytes: ByteArray) {
        cache.mkdirs()
        val file = AtomicFile(File(cache, key))
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (failure: IOException) {
            file.failWrite(stream)
            throw failure
        }
    }

    companion object {
        const val PAGE_SIZE = 20
        private const val RELATED_MODELS_TTL = 24 * 60 * 60 * 1_000L
        private const val MAX_BYTES = 4_000_000L
        private const val BASE = "https://huggingface.co"
    }
}
