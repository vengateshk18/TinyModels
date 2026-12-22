package com.ai.tinymodels.data.imagegen

import com.ai.tinymodels.core.imagegen.ImageModelFile
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.requiredFreeBytes
import com.ai.tinymodels.core.imagegen.validate
import com.ai.tinymodels.core.imagegen.verifyFiles
import com.ai.tinymodels.domain.usecase.model.ContentRangeParser
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption.READ
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex

enum class ImageModelTransferIssue { INVALID_FILE, LOW_STORAGE, IO, BUSY, UNAVAILABLE, LOW_RAM, LICENSE_REQUIRED }

class ImageModelTransferException(val reason: ImageModelTransferIssue, cause: Throwable? = null) :
    Exception(reason.name, cause)

internal class ImageModelPackageStore(
    private val root: File,
    private val availableBytes: () -> Long = { root.usableSpace },
) {
    // Single shared repository instance owns this gate. Keep it for the entire native lease,
    // not just lookup/loading, since the engine can reference mapped weight pages until close.
    private val gate = Mutex()

    suspend fun <T> exclusive(block: suspend () -> T): T {
        if (!gate.tryLock()) transferError(ImageModelTransferIssue.BUSY)
        try {
            return block()
        } finally {
            gate.unlock()
        }
    }

    fun directory(id: String): File = root.resolve(id)
    fun downloadDirectory(manifest: ImageModelManifest): File = stage(downloadName(manifest))
    private fun downloadName(manifest: ImageModelManifest) = ".${manifest.id}.download"

    fun partialDownloadBytes(manifest: ImageModelManifest): Long {
        val dir = root.resolve(downloadName(manifest))
        if (!Files.isDirectory(dir.toPath(), NOFOLLOW_LINKS)) return 0
        return manifest.files.sumOf { file ->
            val part = dir.resolve(file.name)
            if (Files.isRegularFile(part.toPath(), NOFOLLOW_LINKS)) part.length().takeIf { it <= file.sizeBytes } ?: 0L
            else 0L
        }
    }

    fun discardDownload(manifest: ImageModelManifest) = deleteTree(root.resolve(downloadName(manifest)))

    private fun stage(name: String): File = root.resolve(name).also(::requireDirectory)

    fun filesReady(manifest: ImageModelManifest): Boolean {
        val dir = directory(manifest.id)
        return Files.isDirectory(dir.toPath(), NOFOLLOW_LINKS) && manifest.files.all { modelFile ->
            val file = dir.resolve(modelFile.name)
            Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) && file.length() == modelFile.sizeBytes
        }
    }

    /**
     * Same-volume move without copying a checkpoint. Create a second *name* for the same
     * filesystem inode before committing Room; the caller unlinks the old name only after
     * that commit succeeds. A failure or process death never destroys the only good copy.
     */
    suspend fun linkVerifiedLegacy(manifest: ImageModelManifest, source: File): Boolean {
        manifest.validate().getOrThrow()
        val file = manifest.files.single()
        val path = source.toPath()
        if (!Files.isRegularFile(path, NOFOLLOW_LINKS) || Files.size(path) != file.sizeBytes) {
            transferError(ImageModelTransferIssue.INVALID_FILE)
        }
        requireDirectory(root)
        val name = ".${manifest.id}.legacy"
        deleteTree(root.resolve(name))
        val staging = stage(name)
        val job = currentCoroutineContext()
        try {
            val linked = staging.resolve(file.name)
            Files.createLink(linked.toPath(), path)
            val verified = manifest.verifyFiles(staging) { job.ensureActive() }
            job.ensureActive()
            if (verified.isFailure) transferError(ImageModelTransferIssue.INVALID_FILE)
            return promote(manifest, staging)
        } finally {
            deleteTree(staging)
        }
    }

    /** Called under the repository gate. The source's name/path is never used on disk. */
    suspend fun importSingle(
        manifest: ImageModelManifest,
        source: () -> InputStream,
        onProgress: (Long) -> Unit = {},
    ): Boolean {
        manifest.validate().getOrThrow()
        val file = manifest.files.single()
        val name = ".${manifest.id}.import"
        requireDirectory(root)
        deleteTree(root.resolve(name)) // Clean up a partial left by process death.
        requireFreeBytes(manifest.requiredFreeBytes())
        val staging = stage(name)
        try {
            val sha = MessageDigest.getInstance("SHA-256")
            source().use { input ->
                copyImageModelBytes(
                    input, staging.resolve(file.name), 0, file.sizeBytes,
                    { transferError(ImageModelTransferIssue.INVALID_FILE) }, sha, onProgress,
                )
            }
            if (!sha.digest().toHexString().equals(file.sha256, ignoreCase = true)) {
                transferError(ImageModelTransferIssue.INVALID_FILE)
            }
            return promote(manifest, staging)
        } finally {
            deleteTree(staging)
        }
    }

    /**
     * Called under the repository gate. Validate the pinned file before the destination
     * is created, then rewind and export from the very same descriptor.
     */
    suspend fun <T> exportSingle(
        manifest: ImageModelManifest,
        write: suspend (ImageModelFile, InputStream) -> T,
    ): T {
        manifest.validate().getOrThrow()
        val modelFile = manifest.files.singleOrNull() ?: transferError(ImageModelTransferIssue.UNAVAILABLE)
        val dir = directory(manifest.id).toPath()
        val path = dir.resolve(modelFile.name)
        if (!Files.isDirectory(dir, NOFOLLOW_LINKS) || !Files.isRegularFile(path, NOFOLLOW_LINKS)) {
            transferError(ImageModelTransferIssue.UNAVAILABLE)
        }
        return Files.newByteChannel(path, READ, NOFOLLOW_LINKS).use { channel ->
            if (channel.size() != modelFile.sizeBytes) transferError(ImageModelTransferIssue.INVALID_FILE)
            val sha = MessageDigest.getInstance("SHA-256")
            val buffer = ByteBuffer.allocate(128 * 1024)
            var verifiedBytes = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = channel.read(buffer)
                if (count < 0) break
                if (count == 0) throw IOException("Image model source returned an empty read")
                verifiedBytes += count
                if (verifiedBytes > modelFile.sizeBytes) transferError(ImageModelTransferIssue.INVALID_FILE)
                buffer.flip()
                sha.update(buffer)
                buffer.clear()
            }
            if (verifiedBytes != modelFile.sizeBytes ||
                !sha.digest().toHexString().equals(modelFile.sha256, ignoreCase = true)
            ) transferError(ImageModelTransferIssue.INVALID_FILE)
            currentCoroutineContext().ensureActive()
            channel.position(0)
            write(modelFile, Channels.newInputStream(channel))
        }
    }

    /** Returns whether a new directory was installed, for rollback on Room failure. */
    suspend fun promote(manifest: ImageModelManifest, staging: File): Boolean {
        currentCoroutineContext().ensureActive()
        val target = directory(manifest.id)
        if (filesReady(manifest) && manifest.verifyFiles(target).isSuccess) return false
        currentCoroutineContext().ensureActive()
        deleteTree(target)
        // Same private filesystem; incomplete files are never observable in the final directory.
        Files.move(staging.toPath(), target.toPath(), ATOMIC_MOVE)
        return true
    }

    fun requireFreeBytes(bytes: Long) {
        if (availableBytes() < bytes) transferError(ImageModelTransferIssue.LOW_STORAGE)
    }

    fun delete(manifest: ImageModelManifest) {
        deleteTree(directory(manifest.id))
        deleteTree(root.resolve(".${manifest.id}.import"))
        discardDownload(manifest)
    }

    fun deleteAll() = deleteTree(root)

    fun bytesUsed(): Long = if (Files.isDirectory(root.toPath(), NOFOLLOW_LINKS)) {
        Files.walk(root.toPath()).use { paths ->
            paths.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }.mapToLong { it.toFile().length() }.sum()
        }
    } else 0

    private fun requireDirectory(dir: File) {
        if (!dir.mkdirs() && !Files.isDirectory(dir.toPath(), NOFOLLOW_LINKS)) {
            throw IOException("Image model directory unavailable")
        }
    }

    private fun deleteTree(file: File) {
        if (!Files.exists(file.toPath(), NOFOLLOW_LINKS)) return
        Files.walk(file.toPath()).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}

internal fun transferError(reason: ImageModelTransferIssue): Nothing = throw ImageModelTransferException(reason)

/**
 * Require a complete suffix response to resume. A 200 response may replace a prefix but
 * never appends to it. The transfer still checks exact size and SHA-256 before publication.
 */
internal fun downloadWriteOffset(
    requestedOffset: Long,
    totalBytes: Long,
    code: Int,
    contentRange: String?,
    contentLength: Long,
): Long? {
    val offset = when (code) {
        200 -> if (contentRange == null) 0L else return null
        206 -> {
            val range = ContentRangeParser.parse(contentRange) ?: return null
            if (requestedOffset !in 1 until totalBytes || range.start != requestedOffset ||
                range.end != totalBytes - 1 || range.total != totalBytes
            ) return null
            requestedOffset
        }
        else -> return null
    }
    return offset.takeIf { contentLength == -1L || contentLength == totalBytes - offset }
}

internal suspend fun copyImageModelBytes(
    source: InputStream,
    file: File,
    offset: Long,
    total: Long,
    onSizeMismatch: (Boolean) -> Nothing,
    sha: MessageDigest? = null,
    onProgress: (Long) -> Unit = {},
) {
    val buffer = ByteArray(128 * 1024)
    FileOutputStream(file, offset > 0).use { output ->
        var copied = offset
        while (true) {
            currentCoroutineContext().ensureActive()
            val size = source.read(buffer)
            if (size < 0) break
            if (size == 0) throw IOException("Image model source returned an empty read")
            if (size.toLong() > total - copied) onSizeMismatch(true)
            output.write(buffer, 0, size)
            sha?.update(buffer, 0, size)
            copied += size
            onProgress(copied)
        }
        if (copied != total) onSizeMismatch(false)
        output.fd.sync()
    }
}
