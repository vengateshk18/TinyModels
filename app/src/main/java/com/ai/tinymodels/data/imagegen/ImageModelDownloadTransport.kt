package com.ai.tinymodels.data.imagegen

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

/** No authentication, cookies, or fallback to cleartext HTTP; URLs are from the catalog only. */
internal class ImageModelDownloadTransport {
    private val client = OkHttpClient.Builder()
        .followSslRedirects(false)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun download(url: String, part: File, total: Long, progress: (Long) -> Unit) {
        if (part.length() > total && !part.delete()) throw IOException("Oversized partial file")
        val offset = part.length()
        if (attempt(url, part, total, offset, progress)) return
        // A rejected 206/416 does not affect the existing prefix; retry one full response.
        if (offset == 0L || !attempt(url, part, total, 0, progress)) {
            transferError(ImageModelTransferIssue.INVALID_FILE)
        }
    }

    private suspend fun attempt(
        url: String,
        part: File,
        total: Long,
        offset: Long,
        progress: (Long) -> Unit,
    ): Boolean = coroutineScope {
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity").apply {
            if (offset > 0) header("Range", "bytes=$offset-")
        }.build()
        val call = client.newCall(request)
        val cancelNetwork = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.execute().use { response ->
                val encoding = response.header("Content-Encoding")
                if (encoding != null && !encoding.equals("identity", ignoreCase = true)) return@coroutineScope false
                if (response.code == 408 || response.code == 429 || response.code in 500..599) throw IOException("Temporary image download failure")
                val body = response.body ?: return@coroutineScope false
                val writeOffset = downloadWriteOffset(
                    offset, total, response.code, response.header("Content-Range"), body.contentLength(),
                ) ?: return@coroutineScope false
                progress(writeOffset)
                body.byteStream().use { input ->
                    copyImageModelBytes(
                        input, part, writeOffset, total,
                        onSizeMismatch = { tooLong ->
                            if (tooLong) transferError(ImageModelTransferIssue.INVALID_FILE)
                            else throw IOException("Image download interrupted")
                        },
                        onProgress = progress,
                    )
                }
                currentCoroutineContext().ensureActive()
                true
            }
        } finally {
            cancelNetwork.cancel()
        }
    }
}
