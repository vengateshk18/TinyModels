package com.ai.tinymodels.data.imagegen.hub

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.ai.tinymodels.R
import com.ai.tinymodels.core.database.entities.HubImageManifestEntity
import com.ai.tinymodels.core.imagegen.ImageFileRole
import com.ai.tinymodels.core.imagegen.ImageModelFile
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.validate
import com.ai.tinymodels.core.network.HttpException
import com.ai.tinymodels.data.collections.CollectionRateLimit
import com.ai.tinymodels.domain.model.ImageModelFamily
import java.io.IOException
import java.nio.BufferUnderflowException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

enum class HubImageSort { DOWNLOADS, UPDATED, SMALLEST }

data class HubImageRepo(
    val id: String, val downloads: Long?, val lastModified: String?, val tags: List<String>,
    val likes: Long? = null,
) {
    val publisher: String get() = id.substringBefore('/', "")
    val name: String get() = id.substringAfterLast('/')
}

data class HubImagePage(val items: List<HubImageDetails>, val nextOffset: Int?)
data class HubImageDetails(
    val repo: HubImageRepo,
    val files: List<HubImageFile>,
    val rejection: HubImageRejection? = null,
    /** Revision the files were pinned to, when the repo got that far. */
    val revision: String? = null,
    /** License tag the repo declares (for example "creativeml-openrail-m"). */
    val licenseTag: String? = null,
    /** Sizes of every candidate weight in the repo, smallest first, including ones the list did not probe. */
    val weightSizes: List<Long> = emptyList(),
    /** A weight was left unprobed because this page's request budget ran out. */
    internal val needsRetry: Boolean = false,
)

/** Where the license text shown before download comes from. */
sealed interface HubLicenseSource {
    data class RepoFile(val filename: String) : HubLicenseSource
    data class Bundled(val assetPath: String) : HubLicenseSource
}
data class HubImageLicense(val text: String, val hash: String, val acceptanceId: String)

data class HubImageFile(
    val repoId: String,
    val revision: String,
    val filename: String,
    val manifest: ImageModelManifest,
    val licenseTag: String,
    internal val licenseSource: HubLicenseSource,
) {
    fun toEntity(license: HubImageLicense): HubImageManifestEntity = HubImageManifestEntity(
        id = manifest.id,
        repoId = repoId,
        revision = revision,
        file = filename,
        sha256 = manifest.files.single().sha256,
        size = manifest.files.single().sizeBytes,
        family = manifest.family.name,
        minSteps = manifest.minSteps,
        maxSteps = manifest.maxSteps,
        defaultSteps = manifest.defaultSteps,
        defaultGuidance = manifest.defaultGuidance,
        requiresGuidanceOne = manifest.requiresGuidanceOne,
        sampler = manifest.defaultSampler,
        minRamMb = manifest.minRamMb,
        licenseTag = licenseTag,
        licenseText = license.text,
        licenseHash = license.hash,
        addedAt = System.currentTimeMillis(),
    )
}

@Singleton
class HubImageRepository @Inject constructor(
    private val client: OkHttpClient,
    @ApplicationContext private val context: Context,
) {
    private val compatibilityCache = HubImageHeaderCache(context)
    internal var pageBudget: () -> HubImageProbeBudget = { HubImageProbeBudget(16 * 1024 * 1024, 32) }

    private data class CachedStats(val expiry: Long, val repo: HubImageRepo)
    private val statsCache = mutableMapOf<String, CachedStats>()

    /** Downloads, likes and update date for repos the app already knows (the tested catalog). */
    suspend fun stats(repoIds: List<String>): Map<String, HubImageRepo> = coroutineScope {
        repoIds.distinct().filter { HubImageCandidateCheck.repoPattern.matches(it) && ".." !in it }.map { id ->
            async {
                synchronized(candidateLock) { statsCache[id]?.takeIf { it.expiry > System.currentTimeMillis() } }
                    ?.let { return@async id to it.repo }
                val repo = try {
                    val json = JSONObject(readText(api(id).apply {
                        listOf("downloads", "likes", "lastModified").forEach { addQueryParameter("expand", it) }
                    }.build(), MAX_METADATA))
                    HubImageRepo(
                        id, json.optLong("downloads", -1L).takeIf { it >= 0L },
                        json.optString("lastModified").takeIf { it.isNotBlank() }, emptyList(),
                        json.optLong("likes", -1L).takeIf { it >= 0L },
                    )
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    return@async null
                }
                synchronized(candidateLock) { statsCache[id] = CachedStats(System.currentTimeMillis() + STATS_TTL_MS, repo) }
                id to repo
            }
        }.awaitAll().filterNotNull().toMap()
    }

    private val rate = CollectionRateLimit.Shared
    private val https = client.newBuilder().followSslRedirects(false).build()
    private val probes = Semaphore(4)
    private val root = "https://huggingface.co/".toHttpUrl()
    private val listFields = listOf("tags", "downloads", "likes", "lastModified", "gated", "disabled", "siblings", "pipeline_tag")
    private val candidateLock = Any()
    private data class Cached(val expiry: Long, val details: HubImageDetails)
    private val verified = object : LinkedHashMap<String, Cached>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?) = size > 128
    }

    private data class PageKey(val query: String, val offset: Int, val sort: HubImageSort)
    private data class PageCursor(val urls: List<HttpUrl>, val seen: Set<String>, val pending: List<JSONObject> = emptyList())
    private val pageCursors = object : LinkedHashMap<PageKey, PageCursor>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<PageKey, PageCursor>?) = size > 16
    }

    suspend fun list(query: String, offset: Int = 0, sort: HubImageSort = HubImageSort.DOWNLOADS): HubImagePage =
        coroutineScope {
            require(offset in 0..180 && offset % 20 == 0)
            val term = query.trim().take(100)
            val cursor = if (offset == 0) PageCursor(
                listOf("gguf", "stable-diffusion.cpp").map { tag ->
                    api().addQueryParameter("filter", tag)
                        .addQueryParameter("limit", "10")
                        .addQueryParameter("sort", if (sort == HubImageSort.UPDATED) "lastModified" else "downloads")
                        .apply {
                            if (tag == "gguf") addQueryParameter("filter", "text-to-image")
                            // The most downloaded GGUF image repos are multi-GB DiT models. Without a
                            // search, start from the SD 1.x license, which phones can actually run.
                            if (term.isBlank()) addQueryParameter("filter", DEFAULT_LICENSE_FILTER)
                            else addQueryParameter("search", term)
                            listFields.forEach { addQueryParameter("expand", it) }
                        }.build()
                }, emptySet(),
            ) else synchronized(candidateLock) { pageCursors[PageKey(term, offset, sort)] }
                ?: return@coroutineScope HubImagePage(emptyList(), null)
            val responses = cursor.urls.map { url ->
                async {
                    url to try {
                        val payload = readPayload(url, MAX_JSON)
                        Result.success(JSONArray(payload.bytes.decodeToString()).objects().take(10) to payload.next)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: IOException) {
                        Result.failure(error)
                    } catch (error: org.json.JSONException) {
                        Result.failure(error)
                    }
                }
            }.awaitAll()
            if (responses.isNotEmpty() && responses.all { it.second.isFailure }) {
                responses.firstNotNullOfOrNull { it.second.exceptionOrNull() }?.let { throw it }
            }
            val fetched = responses.flatMap { it.second.getOrNull()?.first.orEmpty() }
                .sortedWith(compareByDescending<JSONObject> { if (sort == HubImageSort.UPDATED) it.optString("lastModified") else "" }
                    .thenByDescending { it.optLong("downloads", -1L) })
            // Repos the previous page could not afford to probe go first.
            val raw = (cursor.pending + fetched)
                .distinctBy(::rawModelId)
                .filterNot { rawModelId(it) in cursor.seen }

            val budget = pageBudget()
            val outcomes: List<Result<HubImageDetails?>> = raw.map { data ->
                async {
                    val repo = repo(data) ?: return@async Result.success(null)
                    if (data.optJSONArray("siblings")?.objects()?.none { HubImageCandidateCheck.isWeight(it.optString("rfilename")) } == true) {
                        return@async Result.success(null)
                    }
                    try {
                        Result.success(probes.withPermit { inspect(repo.id, budget, detailsOnly = false) })
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: IOException) {
                        if (error is HttpException && error.code in 400..404) Result.success(null)
                        else Result.failure(error)
                    } catch (_: org.json.JSONException) {
                        Result.success(null)
                    }
                }
            }.awaitAll()
            val checked = outcomes.mapNotNull { it.getOrNull() }.filter { it.files.isNotEmpty() }
            if (checked.isEmpty() && outcomes.isNotEmpty() && outcomes.all { it.isFailure }) {
                outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
            }
            val retry = raw.filterIndexed { index, _ -> outcomes[index].getOrNull()?.needsRetry == true }
            val retryIds = retry.mapTo(hashSetOf(), ::rawModelId)
            val nextUrls = responses.mapNotNull { (url, result) ->
                if (result.isFailure) url else result.getOrNull()?.second
            }.distinct()
            val next = (offset + 20).takeIf { it <= 180 && (nextUrls.isNotEmpty() || retry.isNotEmpty()) }
            if (next != null) synchronized(candidateLock) {
                pageCursors[PageKey(term, next, sort)] = PageCursor(
                    nextUrls, cursor.seen + raw.map(::rawModelId).filterNot { it in retryIds }, retry,
                )
            }
            HubImagePage(
                if (sort == HubImageSort.SMALLEST) checked.sortedBy { it.files.first().manifest.files.single().sizeBytes }
                else checked,
                next,
            )
        }

    private fun rawModelId(json: JSONObject) = json.optString("id").ifBlank { json.optString("modelId") }

    suspend fun details(repoId: String): HubImageDetails {
        require(HubImageCandidateCheck.repoPattern.matches(repoId) && ".." !in repoId)
        synchronized(candidateLock) { verified[repoId]?.takeIf { it.expiry > System.currentTimeMillis() } }
            ?.let { return it.details }
        val result = probes.withPermit { inspect(repoId, HubImageProbeBudget(24 * 1024 * 1024, 16), detailsOnly = true) }
        synchronized(candidateLock) { verified[repoId] = Cached(System.currentTimeMillis() + 120_000L, result) }
        return result
    }

    private sealed interface Probe {
        data class Family(val family: ImageModelFamily) : Probe
        data class Rejected(val reason: HubImageRejection) : Probe
        data object Unchecked : Probe
    }

    private suspend fun inspect(repoId: String, budget: HubImageProbeBudget, detailsOnly: Boolean): HubImageDetails {
        val metadata = JSONObject(readText(api(repoId).apply {
            (listFields + "sha").forEach { addQueryParameter("expand", it) }
        }.build(), MAX_METADATA))
        val tags = metadata.optJSONArray("tags")?.let { list -> List(list.length()) { list.optString(it) } }.orEmpty()
        val declaredLicense = tags.map { it.lowercase() }.singleOrNull { it.startsWith("license:") }?.removePrefix("license:")
        fun rejected(repo: HubImageRepo, reason: HubImageRejection, revision: String? = null) =
            HubImageDetails(repo, emptyList(), reason, revision, declaredLicense)
        val repo = repo(metadata) ?: return rejected(
            HubImageRepo(repoId, metadata.optLong("downloads", -1L).takeIf { it >= 0L },
                metadata.optString("lastModified").takeIf { it.isNotBlank() }, tags,
                metadata.optLong("likes", -1L).takeIf { it >= 0L }),
            if (HubImageCandidateCheck.allowsLicense(declaredLicense)) HubImageRejection.UNSUPPORTED else HubImageRejection.LICENSE,
        )
        if (!repo.id.equals(repoId, ignoreCase = true)) return rejected(repo, HubImageRejection.UNSUPPORTED)
        val revision = metadata.optString("sha").lowercase()
        if (!HubImageCandidateCheck.revisionPattern.matches(revision)) return rejected(repo, HubImageRejection.UNSUPPORTED)
        val tag = HubImageCandidateCheck.checkedRepo(repo.id, repo.tags, false, false)
            ?: return rejected(repo, HubImageRejection.LICENSE, revision)
        val blob = JSONObject(readText(api(repoId).addPathSegment("revision").addPathSegment(revision)
            .addQueryParameter("blobs", "true").build(), MAX_METADATA))
        if (!blob.optString("sha").equals(revision, ignoreCase = true)) return rejected(repo, HubImageRejection.UNSUPPORTED)
        val entries = blob.optJSONArray("siblings")?.objects().orEmpty()
        val license = entries.map { it.optString("rfilename") }.firstOrNull { LICENSE_FILE.matches(it) }
            ?.let { HubLicenseSource.RepoFile(it) }
            ?: HubImageCandidateCheck.bundledLicenseAsset(tag)?.let { HubLicenseSource.Bundled(it) }
            ?: return rejected(repo, HubImageRejection.LICENSE, revision)
        var tooLarge = false
        val choices = entries.mapNotNull { entry ->
            val filename = entry.optString("rfilename")
            if (!HubImageCandidateCheck.isWeight(filename)) return@mapNotNull null
            val lfs = entry.optJSONObject("lfs") ?: return@mapNotNull null
            val digest = lfs.optString("sha256").ifBlank { lfs.optString("oid").removePrefix("sha256:") }
            val size = lfs.optLong("size", entry.optLong("size"))
            if (size > MAX_WEIGHT_BYTES) tooLarge = true
            if (!HubImageCandidateCheck.digestPattern.matches(digest) || size !in MIN_WEIGHT_BYTES..MAX_WEIGHT_BYTES) {
                return@mapNotNull null
            }
            Triple(filename, size, digest.lowercase())
        }.sortedBy { it.second }.take(MAX_LISTED_WEIGHTS)
        val weightSizes = choices.map { it.second }
        if (choices.isEmpty()) {
            return rejected(repo, if (tooLarge) HubImageRejection.TOO_LARGE else HubImageRejection.UNSUPPORTED, revision)
        }
        val reasons = mutableListOf<HubImageRejection>()
        var unchecked = false
        // The list probes only the two smallest files to stay cheap; details checks them all.
        val files = choices.take(if (detailsOnly) MAX_LISTED_WEIGHTS else 2).mapNotNull { (name, size, hash) ->
            val url = resolve(repo.id, revision, name)
            val cacheKey = HubImageManifestEntity.idFor(repo.id, revision, name, hash)
            val hints = repo.tags + listOf(repo.id, name)
            val family = compatibilityCache.family(cacheKey) ?: when (val probe = probeFamily(url, size, hints, budget, detailsOnly)) {
                is Probe.Family -> probe.family
                is Probe.Rejected -> { reasons += probe.reason; return@mapNotNull null }
                Probe.Unchecked -> { unchecked = true; return@mapNotNull null }
            }
            hubManifest(repo, revision, name, size, hash, family, tag, license)
        }
        compatibilityCache.put(files.associate { it.manifest.id to it.manifest.family })
        return HubImageDetails(
            repo, files,
            rejection = if (files.isEmpty() && !unchecked) reasons.firstOrNull() ?: HubImageRejection.UNSUPPORTED else null,
            revision = revision,
            licenseTag = tag,
            weightSizes = weightSizes,
            needsRetry = files.isEmpty() && unchecked,
        )
    }

    private fun hubManifest(
        repo: HubImageRepo, revision: String, name: String, size: Long, hash: String,
        family: ImageModelFamily, tag: String, license: HubLicenseSource,
    ): HubImageFile? {
        val url = resolve(repo.id, revision, name)
        val isSdxs = family == ImageModelFamily.SDXS
        val isLcm = family == ImageModelFamily.SD15_LCM
        val manifest = ImageModelManifest(
            id = HubImageManifestEntity.idFor(repo.id, revision, name, hash),
            displayNameRes = R.string.models_title,
            family = family,
            license = tag,
            files = listOf(ImageModelFile(name, size, hash, ImageFileRole.CHECKPOINT, url.toString())),
            defaultWidth = 512,
            defaultHeight = 512,
            minSteps = if (isSdxs) 1 else if (isLcm) 4 else 12,
            maxSteps = if (isSdxs) 1 else if (isLcm) 8 else 30,
            defaultSteps = if (isSdxs) 1 else if (isLcm) 6 else 20,
            defaultGuidance = if (isSdxs || isLcm) 1f else 7.5f,
            requiresGuidanceOne = isSdxs || isLcm,
            minRamMb = HubImageCandidateCheck.minRamMb(family, size),
            defaultSampler = if (isLcm) "lcm" else "euler_a",
            displayName = name.removeSuffix(".gguf"),
        )
        if (manifest.validate().isFailure) return null
        return HubImageFile(repo.id, revision, name, manifest, tag, license)
    }

    private suspend fun probeFamily(
        url: HttpUrl, size: Long, hints: List<String>, budget: HubImageProbeBudget, detailsOnly: Boolean,
    ): Probe {
        val rounds = if (detailsOnly) intArrayOf(128 * 1024, 1024 * 1024, 4 * 1024 * 1024, 16 * 1024 * 1024)
        else intArrayOf(128 * 1024, 512 * 1024, 2 * 1024 * 1024)
        for (bytes in rounds) {
            if (!budget.claim(bytes)) return Probe.Unchecked
            try {
                return when (val verdict = HubImageCandidateCheck.verdict(GgufTensorHeader.read(readBytes(url, bytes, size)), hints)) {
                    is HubImageVerdict.Compatible -> Probe.Family(verdict.family)
                    is HubImageVerdict.Rejected -> Probe.Rejected(verdict.reason)
                }
            } catch (_: BufferUnderflowException) {
                // The table may extend beyond a valid partial response.
            } catch (_: IllegalArgumentException) {
                return Probe.Rejected(HubImageRejection.UNSUPPORTED)
            } catch (error: HttpException) {
                if (error.code in 400..416) return Probe.Rejected(HubImageRejection.UNSUPPORTED)
                throw error
            }
        }
        return Probe.Rejected(HubImageRejection.UNSUPPORTED)
    }

    suspend fun license(file: HubImageFile): HubImageLicense {
        require(HubImageCandidateCheck.repoPattern.matches(file.repoId) && ".." !in file.repoId &&
            HubImageCandidateCheck.revisionPattern.matches(file.revision))
        val bytes = when (val source = file.licenseSource) {
            is HubLicenseSource.RepoFile -> {
                require(LICENSE_FILE.matches(source.filename))
                readBytes(resolve(file.repoId, file.revision, source.filename), 128 * 1024)
            }
            is HubLicenseSource.Bundled -> {
                require(source.assetPath == HubImageCandidateCheck.bundledLicenseAsset(file.licenseTag))
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.assets.open(source.assetPath).use { it.readBytes() }
                }
            }
        }
        val text = bytes.decodeToString(throwOnInvalidSequence = true)
        require(text.isNotBlank() && text.none { it == '\u0000' })
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return HubImageLicense(text, hash, "${file.repoId}@${file.revision}#$hash")
    }

    private fun repo(json: JSONObject): HubImageRepo? {
        val id = rawModelId(json)
        val tags = json.optJSONArray("tags")?.let { list -> List(list.length()) { list.optString(it) } }.orEmpty()
        val pipeline = json.optString("pipeline_tag")
        val gated = json.optString("gated").lowercase() !in setOf("", "false", "null")
        if (HubImageCandidateCheck.checkedRepo(id, tags + listOf(pipeline), gated, json.optBoolean("disabled")) == null) return null
        return HubImageRepo(
            id, json.optLong("downloads", -1L).takeIf { it >= 0L },
            json.optString("lastModified").takeIf { it.isNotBlank() }, tags,
            json.optLong("likes", -1L).takeIf { it >= 0L },
        )
    }

    private fun api(repo: String? = null): HttpUrl.Builder =
        root.newBuilder().addPathSegments("api/models").apply { repo?.split('/')?.forEach { addPathSegment(it) } }

    private fun resolve(repo: String, revision: String, name: String) =
        root.newBuilder().apply { repo.split('/').forEach { addPathSegment(it) } }
            .addPathSegment("resolve").addPathSegment(revision).addPathSegment(name).build()

    private suspend fun readText(url: HttpUrl, limit: Int) = readBytes(url, limit).decodeToString()

    private data class Payload(val bytes: ByteArray, val next: HttpUrl?)

    private suspend fun readBytes(url: HttpUrl, limit: Int, fileSize: Long? = null): ByteArray =
        readPayload(url, limit, fileSize).bytes

    private suspend fun readPayload(url: HttpUrl, limit: Int, fileSize: Long? = null): Payload =
        rate.request {
            val request = Request.Builder().url(url).apply {
                if (fileSize != null) header("Range", "bytes=0-${limit - 1}")
            }.build()
            suspendCancellableCoroutine { continuation ->
                val call = https.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                    override fun onResponse(call: Call, response: Response) {
                        try {
                            val payload = response.use { receive(it, limit, fileSize) }
                            if (continuation.isActive) continuation.resume(payload)
                        } catch (e: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(e)
                        }
                    }
                })
            }
        }

    private fun receive(response: Response, limit: Int, fileSize: Long?): Payload {
        if (!response.isSuccessful) throw HttpException(response.code, "HTTP ${response.code}", response.header("Retry-After"))
        val body = response.body ?: throw IOException("Missing Hub response")
        if (fileSize != null) {
            val range = response.header("Content-Range")
            if (response.code != 206 || range != "bytes 0-${limit - 1}/$fileSize") {
                throw HttpException(416, "Unexpected GGUF header range")
            }
        } else if (body.contentLength() > limit) throw IOException("Hub response too large")
        val source = body.source()
        val buffer = okio.Buffer()
        while (buffer.size <= limit) {
            val read = source.read(buffer, (limit + 1L - buffer.size).coerceAtMost(8192))
            if (read == -1L) break
        }
        if (buffer.size > limit || (fileSize != null && buffer.size != limit.toLong())) {
            throw IOException("Unexpected Hub response length")
        }
        val next = response.header("Link")?.let { NEXT_LINK.find(it)?.groupValues?.get(1) }
            ?.toHttpUrlOrNull()?.takeIf {
                it.scheme == "https" && it.host == "huggingface.co" && it.port == 443 &&
                    it.encodedPath == "/api/models" && it.username.isEmpty() && it.password.isEmpty() &&
                    it.fragment == null && !it.queryParameter("cursor").isNullOrBlank()
            }
        return Payload(buffer.readByteArray(), next)
    }

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { optJSONObject(it) }.filterNotNull()

    companion object {
        private const val DEFAULT_LICENSE_FILTER = "license:creativeml-openrail-m"
        private const val MIN_WEIGHT_BYTES = 300_000_000L
        private const val MAX_WEIGHT_BYTES = 2_600_000_000L
        private const val STATS_TTL_MS = 10 * 60_000L
        private const val MAX_LISTED_WEIGHTS = 4
        private val NEXT_LINK = Regex("""<([^>]+)>;\s*rel="next"""")
        private const val MAX_JSON = 2 * 1024 * 1024
        private const val MAX_METADATA = 512 * 1024
        private val LICENSE_FILE = Regex("(?i)(license|licence|copying)([_.-][a-z0-9_.-]{1,24})?")
    }
}
