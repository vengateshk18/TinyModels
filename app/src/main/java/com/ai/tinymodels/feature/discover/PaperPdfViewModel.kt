package com.ai.tinymodels.feature.discover

import kotlin.coroutines.cancellation.CancellationException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.Build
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
    private val dispatchers: DispatcherProvider,
    private val positions: PaperReadingPositions
) : ViewModel() {
    val id = saved.get<String>("id").orEmpty()
    val online = network.isOnline
    private val cache = File(context.cacheDir, "paper-pdfs")
    private val shares = File(context.cacheDir, "paper-pdf-shares")
    /** Text search uses PdfRenderer's text layer, which Android added in API 35. */
    val canSearch: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
    private var searchCache: Pair<String, Map<Int, List<List<RectF>>>>? = null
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
                val lastPage = pdfPageIndex(positions.page(id).toFloat(), count)
                PaperPdf(file, count, lastPage, file.length())
            }
        }

    /** The first page of a paper that was downloaded before, or null. */
    suspend fun cover(): Bitmap? = try {
        page(open(useNetwork = false) { }, 0)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    fun recordPage(page: Int, pageCount: Int) = positions.save(id, page, pageCount)

    /** Finds [query] on every page, returning matches in reading order. */
    suspend fun search(pdf: PaperPdf, query: String): List<PdfMatch> = openMutex.withLock {
        withContext(dispatchers.io) {
            val hits = searchCache?.takeIf { it.first == query }?.second ?: findText(pdf, query).also {
                searchCache = query to it
            }
            hits.toSortedMap().flatMap { (page, groups) -> groups.indices.map { PdfMatch(page, it) } }
        }
    }

    /** Highlight rectangles for [page], normalized to 0..1 of the page size. */
    fun highlights(page: Int, query: String): List<List<RectF>> =
        searchCache?.takeIf { it.first == query }?.second?.get(page).orEmpty()

    private fun findText(pdf: PaperPdf, query: String): Map<Int, List<List<RectF>>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return emptyMap()
        return render(pdf.file) { renderer ->
            buildMap {
                for (index in 0 until renderer.pageCount) {
                    renderer.openPage(index).use { page ->
                        val width = page.width.toFloat().coerceAtLeast(1f)
                        val height = page.height.toFloat().coerceAtLeast(1f)
                        val groups = page.searchText(query).map { match ->
                            match.bounds.map { RectF(it.left / width, it.top / height, it.right / width, it.bottom / height) }
                        }.filter { it.isNotEmpty() }
                        if (groups.isNotEmpty()) put(index, groups)
                    }
                }
            }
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
            positions.forget(id)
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

    companion object {
        private val openMutex = Mutex()

        /** Never unlink an AtomicFile being downloaded, shared, rendered or searched. */
        internal fun clearCachedPapers(clear: () -> Unit) {
            check(openMutex.tryLock())
            try {
                clear()
            } finally {
                openMutex.unlock()
            }
        }
    }
}
