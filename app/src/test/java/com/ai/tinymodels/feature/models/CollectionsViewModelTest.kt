package com.ai.tinymodels.feature.models

import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.domain.model.CollectionsPage
import com.ai.tinymodels.domain.model.ModelCollection
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.feature.models.collections.CollectionsPhase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionsViewModelTest {

    private val repository = mockk<ModelRepository>()

    private fun collection(slug: String) =
        ModelCollection(slug = slug, title = slug, description = "", owner = slug.substringBefore('/'), modelIds = listOf("m/1"))

    private val a = collection("google/a")
    private val b = collection("google/b")
    private val c = collection("Qwen/c")

    private fun page(vararg collections: ModelCollection, hasMore: Boolean) =
        AppResult.Success(CollectionsPage(collections.toList(), hasMore))

    private fun TestScope.start(): CollectionsViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return CollectionsViewModel(repository)
    }

    private fun stop(vm: CollectionsViewModel) {
        vm.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `loads the first page on start and lists only usable collections in catalog order`() = runTest {
        coEvery { repository.getCollectionsPage(0) } returns page(a, b, c, hasMore = false)
        coEvery { repository.verifyCollection(a) } returns true
        coEvery { repository.verifyCollection(b) } returns false
        coEvery { repository.verifyCollection(c) } returns true
        val vm = start()
        try {
            runCurrent()
            assertEquals(listOf(a, c), vm.state.value.collections)
            assertEquals(CollectionsPhase.Content, vm.state.value.phase)
            coVerify(exactly = 1) { repository.getCollectionsPage(0) }
        } finally { stop(vm) }
    }

    @Test
    fun `checks at most four collections at a time`() = runTest {
        val many = (1..10).map { collection("google/c$it") }
        val gate = CompletableDeferred<Unit>()
        var active = 0
        var mostAtOnce = 0
        coEvery { repository.getCollectionsPage(0) } returns AppResult.Success(CollectionsPage(many, hasMore = false))
        coEvery { repository.verifyCollection(any()) } coAnswers {
            active++
            mostAtOnce = maxOf(mostAtOnce, active)
            gate.await()
            active--
            true
        }
        val vm = start()
        try {
            runCurrent()
            assertEquals(4, active)
            gate.complete(Unit)
            runCurrent()
            assertEquals(4, mostAtOnce)
            assertEquals(many, vm.state.value.collections)
        } finally { stop(vm) }
    }

    @Test
    fun `collections that could not be checked are counted and checked again on retry`() = runTest {
        coEvery { repository.getCollectionsPage(0) } returns page(a, b, hasMore = false)
        coEvery { repository.verifyCollection(a) } returnsMany listOf(null, true)
        coEvery { repository.verifyCollection(b) } returns true
        val vm = start()
        try {
            runCurrent()
            assertEquals(listOf(b), vm.state.value.collections)
            assertEquals(listOf(a), vm.state.value.unchecked)

            vm.retryUnchecked()
            runCurrent()
            assertEquals(listOf(a, b), vm.state.value.collections)
            assertTrue(vm.state.value.unchecked.isEmpty())
        } finally { stop(vm) }
    }

    @Test
    fun `load more adds the next publishers' collections`() = runTest {
        coEvery { repository.getCollectionsPage(0) } returns page(a, hasMore = true)
        coEvery { repository.getCollectionsPage(1) } returns page(c, hasMore = false)
        coEvery { repository.verifyCollection(any()) } returns true
        val vm = start()
        try {
            runCurrent()
            assertEquals(listOf(a), vm.state.value.collections)
            coVerify(exactly = 0) { repository.getCollectionsPage(1) }

            vm.loadMore()
            runCurrent()
            assertEquals(listOf(a, c), vm.state.value.collections)
            assertTrue(!vm.state.value.canLoadMore)
        } finally { stop(vm) }
    }

    @Test
    fun `a page with nothing usable loads the next one by itself`() = runTest {
        coEvery { repository.getCollectionsPage(0) } returns page(b, hasMore = true)
        coEvery { repository.getCollectionsPage(1) } returns page(c, hasMore = false)
        coEvery { repository.verifyCollection(b) } returns false
        coEvery { repository.verifyCollection(c) } returns true
        val vm = start()
        try {
            runCurrent()
            assertEquals(listOf(c), vm.state.value.collections)
        } finally { stop(vm) }
    }

    @Test
    fun `an empty first two pages stop automatic loading and offer load more`() = runTest {
        for (index in 0..2) coEvery { repository.getCollectionsPage(index) } returns page(hasMore = index < 2)
        val vm = start()
        try {
            runCurrent()
            coVerify(exactly = 0) { repository.getCollectionsPage(2) }
            assertTrue(vm.state.value.canLoadMore)
            vm.loadMore()
            runCurrent()
            coVerify(exactly = 1) { repository.getCollectionsPage(2) }
        } finally { stop(vm) }
    }

    @Test
    fun `completed checks flush when the view model cancels a partial page`() = runTest {
        val backed = mockk<ModelRepository>(
            moreInterfaces = arrayOf(com.ai.tinymodels.domain.repository.CollectionFeedSupport::class),
        )
        val support = backed as com.ai.tinymodels.domain.repository.CollectionFeedSupport
        io.mockk.every { support.collectionPauseSeconds } returns kotlinx.coroutines.flow.flowOf(null)
        coEvery { support.flushCollectionChecks() } returns Unit
        coEvery { backed.getCollectionsPage(0) } returns page(a, b, hasMore = false)
        coEvery { backed.verifyCollection(a) } returns true
        coEvery { backed.verifyCollection(b) } coAnswers { kotlinx.coroutines.awaitCancellation() }
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = CollectionsViewModel(backed)
        try {
            runCurrent()
            assertEquals(listOf(a), vm.state.value.collections)
            vm.viewModelScope.cancel()
            runCurrent()
            coVerify(atLeast = 1) { support.flushCollectionChecks() }
        } finally { stop(vm) }
    }

    @Test
    fun `a failed first page shows the failure and retry loads it again`() = runTest {
        coEvery { repository.getCollectionsPage(0) } returnsMany listOf(
            AppResult.Error(AppError.NoConnection()),
            page(a, hasMore = false)
        )
        coEvery { repository.verifyCollection(a) } returns true
        val vm = start()
        try {
            runCurrent()
            assertEquals(CollectionsPhase.Failed(AppError.NoConnection()), vm.state.value.phase)

            vm.retry()
            runCurrent()
            assertEquals(listOf(a), vm.state.value.collections)
        } finally { stop(vm) }
    }
}
