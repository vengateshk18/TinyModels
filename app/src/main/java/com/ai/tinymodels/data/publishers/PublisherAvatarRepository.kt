package com.ai.tinymodels.data.publishers

import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Real logos for model publishers ("google", "Qwen", "unsloth"…), from Hugging Face's
 * public avatar endpoints. Organizations are tried first, then users. Logos are kept on
 * disk for two weeks; a publisher without one is not asked again for a day. When the
 * network is down an old logo is still shown, and the caller falls back to a letter tile.
 */
class PublisherAvatarRepository(
    private val directory: File,
    private val fetchText: suspend (String) -> String?,
    private val fetchBytes: suspend (String) -> ByteArray?,
    private val clock: () -> Long,
) {
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<ByteArray?>>()

    suspend fun avatar(publisher: String): ByteArray? {
        if (!isPublisher(publisher)) return null
        val key = publisher.lowercase()
        while (true) {
            val fresh = CompletableDeferred<ByteArray?>()
            val existing = inFlight.putIfAbsent(key, fresh)
            if (existing != null) {
                try {
                    return existing.await()
                } catch (_: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    // A disappearing card may cancel its fetch. A surviving caller can retry.
                    continue
                }
            }
            try {
                val result = readOrDownload(key, publisher)
                fresh.complete(result)
                return result
            } catch (failure: Throwable) {
                inFlight.remove(key, fresh)
                fresh.completeExceptionally(failure)
                throw failure
            } finally {
                inFlight.remove(key, fresh)
            }
        }
    }

    private suspend fun readOrDownload(key: String, publisher: String): ByteArray? {
        val image = File(directory, "$key.img")
        val missing = File(directory, "$key.none")
        val now = clock()
        if (image.isFile && now - image.lastModified() < FRESH_TTL_MS) return image.readBytes()
        if (missing.isFile && now - missing.lastModified() < MISSING_TTL_MS) return null
        val fetched = try {
            download(publisher)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return image.takeIf { it.isFile }?.readBytes()
        }
        directory.mkdirs()
        return if (fetched != null) {
            val temp = File(directory, "$key.img.tmp")
            runCatching {
                temp.writeBytes(fetched)
                temp.setLastModified(now)
                Files.move(temp.toPath(), image.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                missing.delete()
            }
            temp.delete()
            fetched
        } else {
            if (image.isFile) return image.readBytes()
            missing.writeText("")
            missing.setLastModified(now)
            null
        }
    }

    private suspend fun download(publisher: String): ByteArray? {
        for (endpoint in endpoints(publisher)) {
            val url = fetchText(endpoint)?.let(::avatarUrl) ?: continue
            return fetchBytes(url)?.takeIf { it.isNotEmpty() && it.size <= MAX_BYTES }
        }
        return null
    }

    companion object {
        const val FRESH_TTL_MS = 14L * 24 * 60 * 60 * 1000
        const val MISSING_TTL_MS = 24L * 60 * 60 * 1000
        private const val MAX_BYTES = 2 * 1024 * 1024
        private val NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,95}")

        fun isPublisher(name: String): Boolean = NAME.matches(name) && ".." !in name

        fun endpoints(publisher: String): List<String> = listOf(
            "https://huggingface.co/api/organizations/$publisher/avatar",
            "https://huggingface.co/api/users/$publisher/avatar",
        )

        /** Only https image addresses are followed. */
        fun avatarUrl(json: String): String? {
            val url = runCatching { JSONObject(json).optString("avatarUrl") }.getOrNull()?.trim().orEmpty()
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            return url.takeIf { uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() }
        }
    }
}
