package com.ai.tinymodels.feature.discover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.AtomicFile
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.data.discover.DiscoverFeed
import com.ai.tinymodels.data.discover.DiscoverFeeds
import com.ai.tinymodels.data.discover.DiscoverSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.sink

internal data class PaperPdf(val file: File, val pageCount: Int, val lastPage: Int, val sizeBytes: Long)

@HiltViewModel
internal class PaperPdfViewModel @Inject constructor(
    saved: SavedStateHandle,
    @ApplicationContext context: Context,
    client: OkHttpClient,
    network: NetworkMonitor,
    private val discover: DiscoverSource,
    private val dispatchers: DispatcherProvider
) : ViewModel() {
    val id = saved.get<String>("id").orEmpty()
    val online = network.isOnline
    private val cache = File(context.cacheDir, "paper-pdfs")
    private val shares = File(context.cacheDir, "paper-pdf-shares")
    private val readingPositions by lazy {
        context.getSharedPreferences("discover_pdf_positions", Context.MODE_PRIVATE)
    }
    private val transport = client.newBuilder().followRedirects(false).build()

    suspend fun open(useNetwork: Boolean, onProgress: (Float?) -> Unit): PaperPdf =
        openMutex.withLock {
            withContext(dispatchers.io) {
                require(DiscoverFeeds.isPaperId(id))
                val file = File(cache, "$id.pdf")
                if (!file.isFile) {
                    if (!useNetwork) throw IOException("PDF is unavailable offline")
                    fetch(file, onProgress)
                }
                val count = try {
                    render(file) { it.pageCount }.also { require(it > 0) }
                } catch (failure: Exception) {
                    file.delete()
                    throw failure
                }
                file.setLastModified(System.currentTimeMillis())
                trimCache(file)
                val lastPage = pdfPageIndex(readingPositions.getInt(id, 0).toFloat(), count)
                PaperPdf(file, count, lastPage, file.length())
            }
        }

    fun recordPage(page: Int) {
        if (readingPositions.getInt(id, 0) != page) {
            readingPositions.edit().putInt(id, page).apply()
        }
    }

    suspend fun title(): String? =
        discover.find(DiscoverFeed.PAPERS, id)?.title?.takeIf(String::isNotBlank)
            ?: discover.paper(id, thumbnail = "", online = false)?.entry?.title?.takeIf(String::isNotBlank)

    suspend fun shareCopy(pdf: PaperPdf): File = openMutex.withLock {
        withContext(dispatchers.io) { stagePaperPdfShare(pdf.file, shares) }
    }

    suspend fun remove(pdf: PaperPdf): Boolean = openMutex.withLock {
        withContext(dispatchers.io) {
            AtomicFile(pdf.file).delete()
            !pdf.file.exists()
        }
    }

    suspend fun page(pdf: PaperPdf, index: Int): Bitmap = openMutex.withLock {
        withContext(dispatchers.io) {
            render(pdf.file) { renderer ->
                renderer.openPage(index).use { page ->
                    val scale = minOf(1.8f, 1_700f / maxOf(page.width, page.height))
                    Bitmap.createBitmap(
                        (page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888
                    ).apply {
                        eraseColor(Color.WHITE)
                        page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
    }

    private fun <T> render(file: File, read: (PdfRenderer) -> T): T {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try {
            PdfRenderer(descriptor)
        } catch (failure: Exception) {
            descriptor.close()
            throw failure
        }
        return renderer.use(read)
    }

    private suspend fun fetch(file: File, onProgress: (Float?) -> Unit): Unit =
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder().url("https://arxiv.org/pdf/$id").build()
            val call = transport.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            continuation.resumeWith(runCatching {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw IOException("arXiv returned HTTP ${response.code}")
                    val body = response.body ?: throw IOException("Empty PDF")
                    cache.mkdirs()
                    val atomic = AtomicFile(file)
                    val stream = atomic.startWrite()
                    try {
                        val sink = stream.sink().buffer()
                        copyPaperPdf(
                            source = body.source(),
                            sink = sink,
                            expectedBytes = body.contentLength(),
                            checkActive = { continuation.context.ensureActive() },
                            onProgress = onProgress
                        )
                        sink.flush()
                        continuation.context.ensureActive()
                        atomic.finishWrite(stream)
                    } catch (failure: Exception) {
                        atomic.failWrite(stream)
                        throw failure
                    }
                }
            })
        }

    private fun trimCache(opened: File) {
        cache.listFiles { candidate ->
            candidate != opened && candidate.isFile && candidate.extension == "pdf"
        }?.sortedByDescending(File::lastModified)?.drop(3)?.forEach { it.delete() }
    }

    private companion object {
        val openMutex = Mutex()
    }
}
