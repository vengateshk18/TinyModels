package com.ai.tinymodels.data.imagegen

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.ai.tinymodels.core.database.GeneratedImageDao
import com.ai.tinymodels.core.database.entities.GeneratedImageEntity
import com.ai.tinymodels.core.database.entities.ImageBenchmarkEntity
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.data.repository.ChatActivityCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class GeneratedImage(
    val id: String,
    val file: File,
    val modelId: String,
    val request: ImageGenerationRequest,
    val createdAt: Long,
    val sizeBytes: Long = file.length(),
    /** Set when it was made from another picture, which is never kept. */
    val startStrength: Float? = null,
) {
    val filePath: String get() = file.path
}

data class ImageBenchmarkResult(
    val modelId: String,
    val loadMs: Long,
    val stepMs: Long,
    val totalMs: Long,
    val peakRamMb: Long,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Pictures made with one model. [msPerPicture] comes from its speed test. */
data class PictureUse(val modelId: String, val count: Int, val lastAt: Long, val newest: File, val msPerPicture: Long?)

data class ImageUsage(val bytes: Long, val count: Int, val wallpaperBytes: Long)

/**
 * The same mutex guards all Room/filesystem transitions, including recovery after process death.
 * The gallery owns only UUID files in generated/. Chat attachments, wallpapers and shares never
 * reference the original file and have independent lifetimes.
 */
@Singleton
class GeneratedImageRepository internal constructor(
    filesDir: File,
    private val cacheDir: File,
    private val dao: GeneratedImageDao,
    private val cipher: ChatActivityCipher,
    /** Publishes a finished PNG to the phone's own photo library under the given file name. */
    private val phoneAlbum: (File, String) -> Unit = { _, _ -> error("No photo library") },
    private val uriFor: (File) -> Uri,
) {
    @Inject constructor(
        @ApplicationContext context: Context,
        dao: GeneratedImageDao,
        cipher: ChatActivityCipher,
    ) : this(context.filesDir, context.cacheDir, dao, cipher, PhoneAlbum(context)::publish, { file ->
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    })

    private val gallery = filesDir.resolve("generated")
    private val wallpapers = filesDir.resolve("chat-wallpapers")
    private val shares = cacheDir.resolve("generated-shares")
    private val renders = cacheDir.resolve("imagegen-tmp")
    private val lock = Mutex()

    suspend fun save(modelId: String, request: ImageGenerationRequest, outputPng: File): GeneratedImage =
        withContext(Dispatchers.IO) {
            require(outputPng.parentFile == renders && outputPng.name.startsWith("render-") &&
                outputPng.extension == "png" && regularFile(outputPng))
            try {
                lock.withLock {
                    val id = UUID.randomUUID().toString()
                    val file = gallery.resolve("$id.png")
                    val row = GeneratedImageEntity(id, seal(id, modelId, request), System.currentTimeMillis())
                    prepare(gallery)
                    val pending = gallery.resolve("$id.pending")
                    check(pending.createNewFile())
                    try {
                        GalleryPng.copy(outputPng, pending, request.width, request.height, row.metadata)
                        currentCoroutineContext().ensureActive()
                        // Finish or roll back as one operation, even if the caller leaves the screen.
                        withContext(NonCancellable) {
                            dao.insert(row)
                            try {
                                Files.move(pending.toPath(), file.toPath(), ATOMIC_MOVE)
                            } catch (failure: Throwable) {
                                dao.delete(id)
                                throw failure
                            }
                        }
                        GeneratedImage(id, file, modelId, request.copy(startImage = null), row.createdAt,
                            startStrength = request.startImage?.strength)
                    } finally {
                        Files.deleteIfExists(pending.toPath())
                    }
                }
            } finally {
                Files.deleteIfExists(outputPng.toPath())
            }
        }

    fun observeAll(): Flow<List<GeneratedImage>> = dao.observeAll()
        .onStart {
            lock.withLock {
                repair()
                val cutoff = System.currentTimeMillis() - java.util.concurrent.TimeUnit.DAYS.toMillis(1)
                expiredGenerationFiles(cacheDir, cutoff).forEach { Files.deleteIfExists(it.toPath()) }
            }
        }
        .map { rows -> lock.withLock { rows.mapNotNull { decode(it) } } }
        .flowOn(Dispatchers.IO)

    /** Models without a picture are left out. */
    fun observeUse(): Flow<List<PictureUse>> = combine(observeAll(), dao.observeBenchmarks()) { images, tests ->
        val times = tests.associate { it.modelId to it.totalMs }
        images.groupBy { it.modelId }.map { (id, made) ->
            val newest = made.maxBy { it.createdAt }
            PictureUse(id, made.size, newest.createdAt, newest.file, times[id])
        }
    }

    fun observeCount(): Flow<Int> = dao.observeCount()

    fun observe(id: String): Flow<GeneratedImage?> = dao.observe(id)
        .distinctUntilChanged()
        .map { row -> lock.withLock { row?.let(::decode) } }
        .flowOn(Dispatchers.IO)

    suspend fun get(id: String): GeneratedImage? = locked { dao.get(id)?.let(::decode) }

    suspend fun delete(id: String) = locked {
        require(ownedId(id))
        withContext(NonCancellable) {
            val file = gallery.resolve("$id.png")
            if (regularFile(file)) Files.deleteIfExists(file.toPath())
            dao.delete(id)
        }
    }

    suspend fun deleteAll() = locked {
        withContext(NonCancellable) {
            ownedFiles(gallery).forEach { Files.deleteIfExists(it.toPath()) }
            dao.deleteAll()
        }
    }

    suspend fun usage(): ImageUsage = locked {
        repair()
        val files = ownedFiles(gallery)
        ImageUsage(files.sumOf { it.length() }, files.size, ownedFiles(wallpapers).sumOf { it.length() })
    }

    suspend fun shareUri(id: String): Uri = uriFor(shareFile(id))

    internal suspend fun shareFile(id: String): File = locked { cleanCopy(id, shares) }

    /**
     * Copies the image into the phone's Pictures/TinyModels album. Like a share, the copy never
     * carries the encrypted prompt, and the temporary file is removed whatever happens.
     */
    suspend fun saveToPhone(id: String) = withContext(Dispatchers.IO) {
        val (copy, createdAt) = locked {
            val image = checkNotNull(dao.get(id)?.let(::decode))
            cleanCopy(id, shares) to image.createdAt
        }
        try {
            phoneAlbum(copy, phoneImageName(createdAt))
        } finally {
            Files.deleteIfExists(copy.toPath())
        }
    }

    fun observeWallpaper(chatId: String): Flow<String?> = dao.observeWallpaper(chatId)
        .distinctUntilChanged()
        .map { path -> path?.takeIf { validWallpaper(it) } }
        .flowOn(Dispatchers.IO)

    internal fun validWallpaper(path: String): Boolean {
        val file = File(path)
        return file.parentFile == wallpapers && ownedId(file.nameWithoutExtension) &&
            file.extension == "png" && regularFile(file)
    }

    suspend fun setChatWallpaper(chatId: String, imageId: String?) = locked {
        val copy = imageId?.let { cleanCopy(it, wallpapers) }
        withContext(NonCancellable) {
            try {
                check(dao.updateWallpaper(chatId, copy?.path) == 1)
            } catch (failure: Throwable) {
                copy?.delete()
                throw failure
            }
            pruneWallpapers()
        }
    }

    /** Call after a chat deletion; a fork can still reference the original's wallpaper. */
    suspend fun cleanWallpapers(clearReferences: Boolean = false) = locked {
        if (clearReferences) dao.clearWallpapers()
        pruneWallpapers()
    }

    private suspend fun pruneWallpapers() {
        val live = dao.wallpaperPaths().toSet()
        ownedFiles(wallpapers).filterNot { it.path in live }.forEach { Files.deleteIfExists(it.toPath()) }
    }

    private suspend fun cleanCopy(id: String, directory: File): File {
        val image = checkNotNull(dao.get(id)?.let(::decode))
        prepare(directory)
        val copy = directory.resolve("${UUID.randomUUID()}.png")
        check(copy.createNewFile())
        return try {
            GalleryPng.copy(image.file, copy, image.request.width, image.request.height)
            copy
        } catch (failure: Throwable) {
            copy.delete()
            throw failure
        }
    }

    private suspend fun repair() {
        val files = ownedFiles(gallery)
        val live = dao.listAll().mapTo(hashSetOf()) { it.id }
        val present = files.filter { it.extension == "png" }.mapTo(hashSetOf()) { it.nameWithoutExtension }
        for (id in live - present) dao.delete(id)
        files.filter { it.extension == "pending" || it.nameWithoutExtension !in live }
            .forEach { Files.deleteIfExists(it.toPath()) }
        pruneWallpapers()
    }

    private fun ownedFiles(directory: File): List<File> {
        if (Files.notExists(directory.toPath(), NOFOLLOW_LINKS)) return emptyList()
        check(Files.isDirectory(directory.toPath(), NOFOLLOW_LINKS))
        return checkNotNull(directory.listFiles()).filter {
            (it.extension == "png" || it.extension == "pending") && ownedId(it.nameWithoutExtension) && regularFile(it)
        }
    }

    private fun regularFile(file: File): Boolean =
        Files.isDirectory(checkNotNull(file.parentFile).toPath(), NOFOLLOW_LINKS) &&
            Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS)

    private fun prepare(directory: File) {
        check(directory.mkdirs() || Files.isDirectory(directory.toPath(), NOFOLLOW_LINKS))
    }

    private fun seal(id: String, modelId: String, request: ImageGenerationRequest): String {
        val params = with(request) {
            JSONObject().put("model", modelId).put("prompt", prompt).put("negative", negativePrompt)
                .put("width", width).put("height", height).put("steps", steps)
                .put("guidance", guidanceScale.toDouble()).put("seed", seed).put("sampler", sampler)
                .put("scheduler", scheduler).put("clipSkip", clipSkip).put("tiled", tiledDecode)
                .apply { startImage?.let { put("startStrength", it.strength.toDouble()) } }
        }
        return checkNotNull(cipher.seal("generated-image:$id", params.toString()))
    }

    private fun decode(row: GeneratedImageEntity): GeneratedImage? {
        if (!ownedId(row.id)) return null
        val file = gallery.resolve("${row.id}.png")
        if (!regularFile(file)) return null
        val raw = cipher.open("generated-image:${row.id}", row.metadata) ?: return null
        return try {
            val params = JSONObject(raw)
            val request = with(params) {
                ImageGenerationRequest(
                    getString("prompt"), getString("negative"), getInt("width"), getInt("height"),
                    getInt("steps"), getDouble("guidance").toFloat(), getLong("seed"), getString("sampler"),
                    optString("scheduler", "discrete"), optInt("clipSkip"), optBoolean("tiled")
                )
            }
            GeneratedImage(row.id, file, params.getString("model"), request, row.createdAt,
                startStrength = params.optDouble("startStrength").toFloat().takeIf { it.isFinite() })
        } catch (_: org.json.JSONException) {
            null
        }
    }

    suspend fun saveBenchmark(result: ImageBenchmarkResult) = with(result) {
        require(modelId.isNotBlank() && loadMs >= 0 && stepMs >= 0 && totalMs >= 0 && peakRamMb >= 0)
        dao.upsertBenchmark(ImageBenchmarkEntity(modelId, loadMs, stepMs, totalMs, peakRamMb, createdAt))
    }

    fun observeBenchmark(modelId: String): Flow<ImageBenchmarkResult?> = dao.observeBenchmark(modelId).map { row ->
        row?.run { ImageBenchmarkResult(modelId, loadMs, stepMs, totalMs, peakRamMb, createdAt) }
    }

    suspend fun clearBenchmarks() = dao.clearBenchmarks()

    private suspend fun <T> locked(block: suspend () -> T): T =
        withContext(Dispatchers.IO) { lock.withLock { block() } }
}

private fun ownedId(id: String): Boolean =
    id.length == 36 && runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)

/** Do not collect in-progress renders, recently shared files, other cache data, or links. */
internal fun expiredGenerationFiles(cacheDir: File, cutoff: Long): List<File> =
    listOf("imagegen-tmp", "generated-shares").flatMap { name ->
        val directory = cacheDir.resolve(name)
        if (!Files.isDirectory(directory.toPath(), NOFOLLOW_LINKS)) return@flatMap emptyList()
        directory.listFiles().orEmpty().filter { file ->
            val ours = if (name == "imagegen-tmp") file.name.startsWith("render-") else ownedId(file.nameWithoutExtension)
            ours && file.extension == "png" && Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) &&
                file.lastModified() in 1 until cutoff
        }
    }

/** A readable, sortable name for the copy saved to the phone, in the phone's own time zone. */
internal fun phoneImageName(createdAt: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String =
    java.text.SimpleDateFormat("'TinyModels_'yyyyMMdd_HHmmss'.png'", java.util.Locale.ROOT)
        .apply { timeZone = zone }
        .format(java.util.Date(createdAt))
