package com.ai.tinymodels.data.repository

import android.content.Context
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.network.HttpException
import com.ai.tinymodels.core.network.HuggingFaceApi
import com.ai.tinymodels.data.collections.CollectionCatalog
import com.ai.tinymodels.domain.model.ModelCollection
import com.ai.tinymodels.domain.repository.CollectionPrefillBudget
import kotlinx.coroutines.withContext
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.net.UnknownHostException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The Collections screen lists publishers' collections page by page and shows only those
 * whose detail screen will have a model — so verification and [ModelRepositoryImpl.getCollectionModels]
 * must agree on every collection.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ModelRepositoryImplCollectionsTest {

    private val cacheDir: File = Files.createTempDirectory("repo-cache").toFile()
    private val context = mockk<Context>(relaxed = true)
    private val api = mockk<HuggingFaceApi>()
    private val dispatchers = object : DispatcherProvider {
        private val test = UnconfinedTestDispatcher()
        override val main = test
        override val io = test
        override val default: CoroutineDispatcher = Dispatchers.Default
    }

    private val owners = CollectionCatalog.owners(0)

    /** List-endpoint payloads per publisher. */
    private var listed: Map<String, List<String>> = emptyMap()
    private var failingOwners: Set<String> = emptySet()

    /** Every model id of a full collection, by slug. */
    private var fullCollections: Map<String, List<String>> = emptyMap()

    /** Model detail payloads by id; a missing id answers 404. */
    private var models: Map<String, String> = emptyMap()
    private var offlineModels: Set<String> = emptySet()

    @Before
    fun setUp() {
        every { context.cacheDir } returns cacheDir
        every { api.listCollections(any(), any(), any()) } answers {
            val owner = firstArg<String?>().orEmpty()
            if (owner in failingOwners) throw UnknownHostException("offline")
            listed[owner].orEmpty().joinToString(",", "[", "]")
        }
        every { api.getCollection(any()) } answers {
            val slug = firstArg<String>()
            collectionJson(slug, fullCollections.getValue(slug))
        }
        every { api.getModelDetails(any(), any()) } answers {
            val id = firstArg<String>()
            if (id in offlineModels) throw UnknownHostException("offline")
            models[id] ?: throw HttpException(404, "HTTP 404: Not Found")
        }
    }

    private fun repo(scheduler: DispatcherProvider = dispatchers) = ModelRepositoryImpl(context, mockk(relaxed = true), mockk(relaxed = true), api, scheduler)

    private fun collectionJson(slug: String, modelIds: List<String>): String {
        val items = modelIds.joinToString(",") { """{"type":"model","id":"$it"}""" }
        return """{"slug":"$slug","title":"${slug.substringAfter('/')}","description":"",""" +
            """"owner":{"name":"${slug.substringBefore('/')}"},"items":[$items]}"""
    }

    private fun modelJson(id: String, files: List<String>): String {
        val siblings = files.joinToString(",") { """{"rfilename":"$it"}""" }
        return """{"id":"$id","modelId":"$id","author":"${id.substringBefore('/')}",""" +
            """"tags":[],"pipeline_tag":"text-generation","siblings":[$siblings]}"""
    }

    private fun runnable(id: String) = id to modelJson(id, listOf("model.litertlm"))

    private fun collection(slug: String, preview: List<String>) =
        ModelCollection(slug = slug, title = slug, description = "", owner = slug.substringBefore('/'), modelIds = preview)

    // ---- Pages ----

    @Test
    fun `a page lists its publishers' collections in catalog order without duplicates`() = runTest {
        listed = mapOf(
            owners[1] to listOf(
                collectionJson("${owners[1]}/b", listOf("x/1")),
                collectionJson("${owners[0]}/a", listOf("x/1"))
            ),
            owners[0] to listOf(collectionJson("${owners[0]}/a", listOf("x/1")))
        )

        val page = (repo().getCollectionsPage(0) as AppResult.Success).data

        assertEquals(listOf("${owners[0]}/a", "${owners[1]}/b"), page.collections.map { it.slug })
        assertTrue(page.hasMore)
        owners.forEach { owner ->
            verify(exactly = 1) {
                api.listCollections(owner, CollectionCatalog.COLLECTIONS_PER_OWNER, "trending")
            }
        }
    }

    @Test
    fun `a partial auto page is replayable when the user chooses to continue`() = runTest {
        listed = owners.associateWith { owner -> listOf(collectionJson("$owner/c", listOf("x/1"))) }
        val repo = repo()
        val partial = withContext(CollectionPrefillBudget(2)) { repo.getCollectionsPage(0) }
        assertTrue(partial is AppResult.Error)
        val complete = (repo.getCollectionsPage(0) as AppResult.Success).data
        assertEquals(owners.map { "$it/c" }, complete.collections.map { it.slug })
    }

    @Test
    fun `one publisher failing does not fail the page`() = runTest {
        failingOwners = setOf(owners[0])
        listed = mapOf(owners[1] to listOf(collectionJson("${owners[1]}/b", listOf("x/1"))))

        val page = (repo().getCollectionsPage(0) as AppResult.Success).data

        assertEquals(listOf("${owners[1]}/b"), page.collections.map { it.slug })
        assertEquals(owners.size - 1, page.checkedPublishers)
    }

    @Test
    fun `the page fails only when every publisher fails`() = runTest {
        failingOwners = owners.toSet()

        val result = repo().getCollectionsPage(0)

        assertTrue((result as AppResult.Error).error is AppError.NoConnection)
    }

    @Test
    fun `the last page has no more`() = runTest {
        val page = (repo().getCollectionsPage(CollectionCatalog.pageCount - 1) as AppResult.Success).data

        assertFalse(page.hasMore)
    }

    // ---- One rule for the list and the detail screen ----

    @Test
    fun `a collection whose first models cannot run is hidden and opens empty`() = runTest {
        val ids = listOf("o/readme-only", "o/big-70B") + (3..30).map { "o/m$it" }
        fullCollections = mapOf("o/c" to ids)
        models = mapOf(
            "o/readme-only" to modelJson("o/readme-only", listOf("README.md", "model.safetensors")),
            "o/big-70B" to modelJson("o/big-70B", listOf("big-70B-Q4_K_M.gguf")),
            runnable("o/m25")
        )
        val repo = repo()

        assertEquals(false, repo.verifyCollection(collection("o/c", ids.take(4))))
        val detail = (repo.getCollectionModels("o/c") as AppResult.Success).data
        assertTrue(detail.models.isEmpty())
    }

    @Test
    fun `a collection containing only diffusion GGUF is hidden`() = runTest {
        fullCollections = mapOf("o/c" to listOf("o/diffusion"))
        models = mapOf("o/diffusion" to modelJson("o/diffusion", listOf("model.gguf"))
            .replace("text-generation", "text-to-image"))
        val repo = repo()
        assertEquals(false, repo.verifyCollection(collection("o/c", listOf("o/diffusion"))))
        val detail = (repo.getCollectionModels("o/c") as AppResult.Success).data
        assertTrue(detail.models.isEmpty())
    }

    @Test
    fun `a collection that is shown opens with the model that made it eligible`() = runTest {
        val ids = listOf("o/readme-only", "o/gone", "o/small-1B")
        fullCollections = mapOf("o/c" to ids)
        models = mapOf(
            "o/readme-only" to modelJson("o/readme-only", listOf("README.md")),
            runnable("o/small-1B")
        )
        val repo = repo()

        assertEquals(true, repo.verifyCollection(collection("o/c", ids.take(1))))
        val detail = (repo.getCollectionModels("o/c") as AppResult.Success).data
        assertEquals(listOf("o/small-1B"), detail.models.map { it.modelId })
        assertEquals(1, detail.collection.itemCount)
    }

    @Test
    fun `a removed model is not eligible rather than unknown`() = runTest {
        fullCollections = mapOf("o/c" to listOf("o/gone"))

        assertEquals(false, repo().verifyCollection(collection("o/c", listOf("o/gone"))))
    }

    @Test
    fun `a network failure leaves the answer unknown and the detail screen asks to retry`() = runTest {
        fullCollections = mapOf("o/c" to listOf("o/a"))
        offlineModels = setOf("o/a")
        val repo = repo()

        assertNull(repo.verifyCollection(collection("o/c", listOf("o/a"))))
        val detail = repo.getCollectionModels("o/c")
        assertTrue((detail as AppResult.Error).error is AppError.NoConnection)
    }

    @Test
    fun `a preview hit needs no full collection and its model details are reused`() = runTest {
        fullCollections = mapOf("o/c" to listOf("o/a"))
        models = mapOf(runnable("o/a"))
        val repo = repo()
        assertEquals(true, repo.verifyCollection(collection("o/c", listOf("o/a"))))
        verify(exactly = 0) { api.getCollection("o/c") }
        assertTrue(repo.getCollectionModels("o/c") is AppResult.Success)
        assertTrue(repo.getModelDetails("o/a") is AppResult.Success)
        verify(exactly = 1) { api.getModelDetails("o/a", any()) }
    }

    @Test
    fun `429 pauses a model lookup and retries it once after ten seconds`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = repo(object : DispatcherProvider {
            override val main = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        })
        every { api.getModelDetails("o/a", any()) } throws HttpException(429, "busy") andThen
            modelJson("o/a", listOf("model.litertlm"))
        val result = async { repo.getModelDetails("o/a") }
        runCurrent()
        assertFalse(result.isCompleted)
        advanceTimeBy(10_000)
        runCurrent()
        assertTrue(result.await() is AppResult.Success)
        verify(exactly = 2) { api.getModelDetails("o/a", any()) }
    }

    @Test
    fun `answers are remembered in the app cache`() = runTest {
        fullCollections = mapOf("o/c" to listOf("o/a"))
        models = mapOf(runnable("o/a"))
        val repo = repo()

        assertEquals(true, repo.verifyCollection(collection("o/c", listOf("o/a"))))
        assertEquals(true, repo.verifyCollection(collection("o/c", listOf("o/a"))))

        verify(exactly = 0) { api.getCollection("o/c") }
        val cache = File(cacheDir, "collections/checked-v2.json")
        assertFalse(cache.isFile)
        repo.flushCollectionChecks()
        assertTrue(cache.isFile)
    }
}
