package com.ai.tinymodels.data.imagegen.collections

import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.network.HuggingFaceApi
import com.ai.tinymodels.data.imagegen.hub.HubImageDetails
import com.ai.tinymodels.data.imagegen.hub.HubImageRepo
import com.ai.tinymodels.data.imagegen.hub.HubImageRepository
import com.ai.tinymodels.domain.model.ModelCollection
import com.ai.tinymodels.feature.models.ImageCollectionsViewModel
import com.ai.tinymodels.feature.models.collections.CollectionsPhase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImageCollectionRepositoryTest {
    private val api = mockk<HuggingFaceApi>()
    private val hub = mockk<HubImageRepository>()
    private val dispatchers = object : DispatcherProvider {
        override val main = Dispatchers.Unconfined
        override val io = Dispatchers.Unconfined
        override val default = Dispatchers.Unconfined
    }
    private val repository = ImageCollectionRepository(api, hub, dispatchers)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun json(slug: String, title: String = "Pictures", vararg ids: String) =
        """{"slug":"$slug","title":"$title","owner":{"name":"${slug.substringBefore('/')}"},"items":[${ids.joinToString(",") { """{"type":"model","id":"$it"}""" }}]}"""

    private fun answer(works: Set<String>) = coEvery { hub.details(any()) } answers {
        val id = firstArg<String>()
        HubImageDetails(HubImageRepo(id, 1, null, emptyList()), if (id in works) listOf(mockk()) else emptyList())
    }

    private fun collection(vararg ids: String) = ModelCollection("a/b", "t", "", "a", modelIds = ids.toList())

    @Test fun `the list holds chosen publishers only`() {
        assertTrue(ImageCollectionRepository.SLUGS.size >= 4)
        assertTrue(ImageCollectionRepository.SLUGS.all { Regex("[\\w-]+/[a-z0-9-]+-[0-9a-f]{24}").matches(it) })
    }

    @Test fun `loads every collection in order and skips one that is gone or has an adult title`() = runTest {
        val (first, second, third) = ImageCollectionRepository.SLUGS
        every { api.getCollection(any()) } answers { json(firstArg(), "Pictures", "m/1") }
        every { api.getCollection(second) } throws IOException("404")
        every { api.getCollection(third) } returns json(third, "nsfw porn", "m/1")
        val slugs = (repository.all() as AppResult.Success).data.map { it.slug }
        assertEquals(ImageCollectionRepository.SLUGS - second - third, slugs)
        assertEquals(first, slugs.first())
    }

    @Test fun `being offline is an error and not an empty list`() = runTest {
        every { api.getCollection(any()) } throws UnknownHostException()
        assertTrue((repository.all() as AppResult.Error).error is AppError.NoConnection)
    }

    @Test fun `a collection works once one model does and likely models are checked first`() = runTest {
        answer(works = setOf("m/sd-v1-5-GGUF"))
        assertEquals(true, repository.works(collection("m/flux", "m/sdxl-GGUF", "m/sd-v1-5-GGUF")))
        coVerify(exactly = 1) { hub.details(any()) }
        assertEquals(false, repository.works(collection("m/flux")))
    }

    @Test fun `a failed check is unknown and never a no`() = runTest {
        coEvery { hub.details(any()) } throws IOException()
        assertNull(repository.works(collection("m/a")))
    }

    @Test fun `opening keeps the collection's order and only the models that run`() = runTest {
        every { api.getCollection("a/b") } returns json("a/b", "Pictures", "m/1", "m/2", "m/3")
        answer(works = setOf("m/1", "m/3"))
        assertEquals(listOf("m/1", "m/3"), (repository.open("a/b") as AppResult.Success).data.models.map { it.repo.id })
        coEvery { hub.details(any()) } throws UnknownHostException()
        assertTrue(repository.open("a/b") is AppResult.Error)
    }

    @Test fun `the screen lists what works and can try again`() = runTest {
        every { api.getCollection(any()) } throws UnknownHostException()
        val vm = ImageCollectionsViewModel(repository)
        assertTrue(vm.state.value.phase is CollectionsPhase.Failed)
        val good = ImageCollectionRepository.SLUGS.first()
        every { api.getCollection(any()) } answers { json(firstArg(), "Pictures", if (firstArg<String>() == good) "m/yes" else "m/no") }
        answer(works = setOf("m/yes"))
        vm.retry()
        assertEquals(listOf(good), vm.state.value.collections.map { it.slug })
        assertEquals(CollectionsPhase.Content, vm.state.value.phase)
    }
}
