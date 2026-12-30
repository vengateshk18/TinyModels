package com.ai.tinymodels.core.imagegen

import android.content.Context
import com.ai.tinymodels.data.imagegen.ImageModelDownloadTransport
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Trusted output classifier; never imported, backed up, bundled, or selected by a user model. */
internal object ImageSafetyWeights {
    const val BYTES = 22_527_617L
    const val SHA256 = "7b81155313d894bba3a3b9bace059a6da2a0c509d10cea43fcb0b3c5a4edd26d"
    private const val FILE_NAME = "marqo-nsfw-384.onnx"
    private const val URL = "https://huggingface.co/Marqo/nsfw-image-detection-384/resolve/b2d8f0c3abe6e05062288460ecf58e42ea690e84/onnx/model.onnx"
    private val transfer = Mutex()
    private val transport by lazy { ImageModelDownloadTransport() }

    fun file(context: Context): File = File(File(context.noBackupFilesDir, "image-safety"), FILE_NAME)

    fun isVerified(context: Context): Boolean = isVerifiedSafetyFile(file(context), BYTES, SHA256)

    /** What a stopped download left behind. */
    fun partialBytes(context: Context): Long = File(file(context).parentFile, "$FILE_NAME.part").length()

    /** Image Studio asks for it again before the next picture. A running check keeps the file it has open. */
    suspend fun remove(context: Context) = withContext(Dispatchers.IO) {
        transfer.withLock { file(context).parentFile?.deleteRecursively(); Unit }
    }

    fun isVerifiedMappedBuffer(weights: ByteBuffer): Boolean =
        weights.remaining().toLong() == BYTES &&
            MessageDigest.getInstance("SHA-256").apply { update(weights.asReadOnlyBuffer()) }.digest().safetyHex() == SHA256

    suspend fun download(context: Context, progress: (Long) -> Unit) = withContext(Dispatchers.IO) {
        withTimeout(180_000L) {
            transfer.withLock {
                if (isVerified(context)) return@withLock
                val target = file(context)
                val dir = checkNotNull(target.parentFile)
                if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Could not create safety model directory")
                val partial = File(dir, "$FILE_NAME.part")
                if (partial.length() != BYTES) transport.download(URL, partial, BYTES, progress)
                publishVerifiedSafetyFile(partial, target, BYTES, SHA256) {
                    currentCoroutineContext().ensureActive()
                }
            }
        }
    }
}

internal fun isVerifiedSafetyFile(file: File, expectedBytes: Long, expectedSha256: String): Boolean {
    if (!file.isFile || file.length() != expectedBytes) return false
    return try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var remaining = expectedBytes
            while (remaining > 0) {
                val count = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                if (count <= 0) return false
                digest.update(buffer, 0, count)
                remaining -= count
            }
            if (input.read() != -1) return false
        }
        digest.digest().safetyHex() == expectedSha256
    } catch (_: IOException) {
        false
    }
}

internal suspend fun publishVerifiedSafetyFile(
    partial: File, target: File, expectedBytes: Long, expectedSha256: String, checkActive: suspend () -> Unit,
) {
    if (!isVerifiedSafetyFile(partial, expectedBytes, expectedSha256)) {
        partial.delete()
        throw IOException("Image safety model verification failed")
    }
    checkActive()
    Files.move(partial.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

private fun ByteArray.safetyHex(): String = joinToString("") { "%02x".format(it) }
