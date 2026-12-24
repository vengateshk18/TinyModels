package com.ai.tinymodels.data.imagegen.hub

import android.content.Context
import android.content.SharedPreferences
import com.ai.tinymodels.domain.model.ImageModelFamily
import io.mockk.every
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class HubImageRepositoryTest {
    private val repo = "kostakoff/Stable-Diffusion-v1-5-GGUF"
    private val revision = "a".repeat(40)
    private val checksum = "b".repeat(64)
    private val filename = "v1-5-pruned-emaonly-q8_0.gguf"
    private val fullSize = 1_763_578_176L
    private val licenseText = "Fixture license text for offline test"
    private val requests = Collections.synchronizedList(mutableListOf<Request>())

    private val bundledRailText = "Bundled CreativeML Open RAIL-M text"

    private fun meta(id: String, licenseTag: String = "creativeml-openrail-m") =
        """{"id":"$id","sha":"$revision","downloads":123,"likes":7,"lastModified":"2026-11-02T10:00:00.000Z","tags":["gguf","license:$licenseTag"],"siblings":[{"rfilename":"$filename"}]}"""

    private fun fixture(
        invalidRange: Boolean = false,
        noLicense: Boolean = false,
        licenseTag: String = "creativeml-openrail-m",
        firstPage: List<String> = listOf(repo, "fixture/unavailable"),
        extraWeights: List<Pair<String, Long>> = emptyList(),
    ): HubImageRepository {
        val prefs = mockk<SharedPreferences>()
        every { prefs.getString(any(), null) } returns null
        every { prefs.all } returns emptyMap()
        every { prefs.edit() } returns mockk(relaxed = true)
        val assets = mockk<android.content.res.AssetManager>()
        every { assets.open(com.ai.tinymodels.core.imagegen.ImageModelCatalog.RAIL_M_ASSET) } answers {
            java.io.ByteArrayInputStream(bundledRailText.encodeToByteArray())
        }
        val context = mockk<Context>()
        every { context.getSharedPreferences(any(), any()) } returns prefs
        every { context.assets } returns assets
        val known = firstPage.filterNot { it == "fixture/unavailable" } + repo
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val path = request.url.encodedPath
            val id = known.firstOrNull { path.startsWith("/api/models/$it") || path.startsWith("/$it/") }
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("fixture")
            when {
                path == "/api/models" -> {
                    val cursor = request.url.queryParameter("cursor")
                    if (cursor == null) {
                        response.header("Link", "<https://huggingface.co/api/models?cursor=tail>; rel=\"next\"")
                        response.code(200).body(firstPage.joinToString(",", "[", "]") { meta(it, licenseTag) }.toResponseBody())
                    } else response.code(200).body("[${meta(repo, licenseTag)}]".toResponseBody())
                }
                path == "/api/models/fixture/unavailable" -> response.code(404).body("missing".toResponseBody())
                id != null && path == "/api/models/$id" -> response.code(200).body(meta(id, licenseTag).toResponseBody())
                id != null && path == "/api/models/$id/revision/$revision" -> {
                    val license = if (noLicense) "" else """,{"rfilename":"LICENSE"}"""
                    val extra = extraWeights.joinToString("") { (name, size) ->
                        """,{"rfilename":"$name","lfs":{"sha256":"${name.length.toString().padStart(64, 'c')}","size":$size}}"""
                    }
                    response.code(200).body("""{"sha":"$revision","siblings":[{"rfilename":"$filename","lfs":{"sha256":"$checksum","size":$fullSize}}$extra$license]}""".toResponseBody())
                }
                id != null && path.startsWith("/$id/resolve/$revision/") && path.endsWith(".gguf") -> {
                    val size = extraWeights.firstOrNull { path.endsWith("/${it.first}") }?.second ?: fullSize
                    val range = request.header("Range") ?: error("Full model downloads must never be requested")
                    val end = range.removePrefix("bytes=0-").toInt()
                    check(end in 0 until 16 * 1024 * 1024)
                    response.code(if (invalidRange) 200 else 206)
                        .header("Content-Range", "bytes 0-$end/$size")
                        .body(header(end + 1).toResponseBody())
                }
                id != null && path == "/$id/resolve/$revision/LICENSE" -> response.code(200).body(licenseText.toResponseBody())
                else -> error("Unexpected request: ${request.url}")
            }.build()
        }.build()
        return HubImageRepository(client, context)
    }

    private fun header(size: Int): ByteArray = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(0x46554747).putInt(3).putLong(3).putLong(0)
        listOf(
            "model.diffusion_model.input_blocks.1.1.transformer_blocks.0.attn2.to_k.weight",
            "cond_stage_model.transformer.text_model.embeddings.token_embedding.weight",
            "first_stage_model.decoder.conv_in.weight",
        ).forEach { name ->
            val bytes = name.encodeToByteArray()
            putLong(bytes.size.toLong()).put(bytes).putInt(2).putLong(768).putLong(320).putInt(0).putLong(0)
        }
    }.array()

    @Test fun browseAndPinnedDetailQualifyWithoutDownloadingWeights() = runBlocking {
        val hub = fixture()
        val page = hub.list("stable diffusion")
        assertEquals(listOf(repo), page.items.map { it.repo.id })
        assertEquals(20, page.nextOffset)
        assertTrue(requests.any { it.url.queryParameter("search") == "stable diffusion" })
        assertTrue(requests.any { it.url.encodedPath.endsWith("fixture/unavailable") })
        val file = hub.details(repo).files.single()
        assertEquals(ImageModelFamily.SD15, file.manifest.family)
        val acceptance = hub.license(file)
        val registered = file.toEntity(acceptance)
        assertEquals(revision, registered.revision)
        assertEquals(checksum, registered.sha256)
        assertEquals(fullSize, registered.size)
        assertEquals(licenseText, registered.licenseText)
        assertEquals(acceptance.hash, registered.licenseHash)
        val tail = hub.list("stable diffusion", offset = 20)
        assertTrue(tail.items.isEmpty()) // Already emitted on the first page.
        assertNull(tail.nextOffset)
        assertTrue(requests.any { it.url.queryParameter("cursor") == "tail" })
    }

    @Test fun rejectsAnUnboundedResponseEvenWithACompatibleHeader() = runBlocking {
        assertTrue(fixture(invalidRange = true).details(repo).files.isEmpty())
        assertTrue(requests.any { it.header("Range") != null })
    }

    @Test fun aPinnedRepoWithoutLicenseTextNeverProbesTheWeight() = runBlocking {
        val details = fixture(noLicense = true, licenseTag = "mit").details(repo)
        assertTrue(details.files.isEmpty())
        assertEquals(HubImageRejection.LICENSE, details.rejection)
        assertFalse(requests.any { it.header("Range") != null })
    }

    @Test fun railReposWithoutALicenseFileUseTheBundledLicenseText() = runBlocking {
        val hub = fixture(noLicense = true)
        val file = hub.details(repo).files.single()
        val license = hub.license(file)
        assertEquals(bundledRailText, license.text)
        assertTrue(license.acceptanceId.startsWith("$repo@$revision#"))
        assertFalse(requests.any { it.url.encodedPath.endsWith("/LICENSE") })
    }

    @Test fun emptyBrowseStartsWithLicenseFilteredStableDiffusionQueries() = runBlocking {
        fixture().list("")
        val lists = requests.filter { it.url.encodedPath == "/api/models" && it.url.queryParameter("cursor") == null }
        assertEquals(2, lists.size)
        lists.forEach { request ->
            assertNull(request.url.queryParameter("search"))
            assertTrue(request.url.queryParameterValues("filter").contains("license:creativeml-openrail-m"))
        }
        assertTrue(lists.any { "stable-diffusion.cpp" in it.url.queryParameterValues("filter") })
        assertTrue(lists.any { it.url.queryParameterValues("filter").containsAll(listOf("gguf", "text-to-image")) })
    }

    @Test fun reposSkippedByTheProbeBudgetComeBackOnTheNextPage() = runBlocking {
        val second = "fixture/second-sd15"
        val hub = fixture(firstPage = listOf(repo, second))
        hub.pageBudget = { HubImageProbeBudget(16 * 1024 * 1024, 1) }
        val first = hub.list("sd")
        assertEquals(1, first.items.size)
        val next = hub.list("sd", offset = first.nextOffset!!)
        val all = (first.items + next.items).map { it.repo.id }.toSet()
        assertEquals(setOf(repo, second), all)
    }

    @Test fun listRowsCountEveryCandidateFileEvenWhenOnlyTheSmallestAreProbed() = runBlocking {
        val hub = fixture(extraWeights = listOf("model-q5_0.gguf" to 1_900_000_000L, "model-q8_0.gguf" to 2_100_000_000L))
        val listed = hub.list("sd").items.single()
        assertEquals(2, listed.files.size)
        assertEquals(listOf(fullSize, 1_900_000_000L, 2_100_000_000L), listed.weightSizes)
        assertEquals(3, hub.details(repo).files.size)
    }

    @Test fun catalogRepoStatsComeFromOneMetadataCallEach() = runBlocking {
        val hub = fixture()
        val stats = hub.stats(listOf(repo))
        assertEquals(123L, stats.getValue(repo).downloads)
        assertEquals(7L, stats.getValue(repo).likes)
        hub.stats(listOf(repo))
        assertEquals(1, requests.count { it.url.encodedPath == "/api/models/$repo" })
    }
}
