package com.ai.tinymodels.feature.models

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.feature.imagegen.imageDeviceSnapshot
import com.ai.tinymodels.data.imagegen.hub.HubImageDetails
import com.ai.tinymodels.data.imagegen.hub.HubImagePage
import com.ai.tinymodels.data.imagegen.hub.HubImageRepo
import com.ai.tinymodels.data.imagegen.hub.HubImageRepository
import com.ai.tinymodels.data.imagegen.hub.HubImageSort
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImageHubBrowseViewModelTest {
    private val hub = mockk<HubImageRepository>()
    private val models = mockk<ImageModelRepository>()
    private val context = mockk<Context>(relaxed = true)

    private fun details(id: String) = HubImageDetails(HubImageRepo(id, 1, null, emptyList()), emptyList())

    private fun TestScope.start(): ImageHubBrowseViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        mockkObject(MemoryUtils)
        every { MemoryUtils.totalRamBytes(any()) } returns 8L * 1024 * 1024 * 1024
        mockkStatic("com.ai.tinymodels.feature.imagegen.ImageDeviceProbeKt")
        every { context.imageDeviceSnapshot() } returns mockk(relaxed = true)
        every { models.observeModels() } returns flowOf(emptyList())
        coEvery { hub.stats(any()) } returns emptyMap()
        val test = StandardTestDispatcher(testScheduler)
        val dispatchers = object : com.ai.tinymodels.core.common.DispatcherProvider {
            override val main = test
            override val io = test
            override val default = test
        }
        return ImageHubBrowseViewModel(context, hub, models, dispatchers)
    }

    private fun stop(vm: ImageHubBrowseViewModel) {
        vm.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @After fun clear() = unmockkAll()

    @Test fun typingQuicklySearchesTheHubOnceAfterThePause() = runTest {
        coEvery { hub.list(any(), any(), any()) } returns HubImagePage(emptyList(), null)
        val vm = start()
        try {
            vm.update("d", HubImageSort.DOWNLOADS)
            advanceTimeBy(200)
            vm.update("dr", HubImageSort.DOWNLOADS)
            advanceTimeBy(600)
            runCurrent()
            coVerify(exactly = 0) { hub.list("d", any(), any()) }
            coVerify(exactly = 1) { hub.list("dr", 0, HubImageSort.DOWNLOADS) }
        } finally { stop(vm) }
    }

    @Test fun anEmptyQueryLoadsAtOnceAndLoadMoreAppendsTheNextPage() = runTest {
        coEvery { hub.list("", 0, HubImageSort.DOWNLOADS) } returns HubImagePage(listOf(details("a/one")), 20)
        coEvery { hub.list("", 20, HubImageSort.DOWNLOADS) } returns HubImagePage(listOf(details("b/two")), null)
        val vm = start()
        try {
            vm.update("", HubImageSort.DOWNLOADS)
            runCurrent()
            assertEquals(listOf("a/one"), vm.hubState.value.rows.map { it.repo.id })
            assertEquals(20, vm.hubState.value.next)
            vm.loadMore()
            runCurrent()
            assertEquals(listOf("a/one", "b/two"), vm.hubState.value.rows.map { it.repo.id })
            assertFalse(vm.hubState.value.loading)
        } finally { stop(vm) }
    }

    @Test fun noConnectionIsReportedAsOfflineRatherThanABrokenList() = runTest {
        coEvery { hub.list(any(), any(), any()) } throws UnknownHostException("huggingface.co")
        val vm = start()
        try {
            vm.update("", HubImageSort.DOWNLOADS)
            runCurrent()
            assertTrue(vm.hubState.value.failed)
            assertTrue(vm.hubState.value.offline)
        } finally { stop(vm) }
    }

    @Test fun testedModelsGetTheirHubStatsFromOneLookup() = runTest {
        val vm = start()
        val repos = ImageModelCatalog.entries.mapNotNull(::imageCatalogRepo).distinct()
        coEvery { hub.stats(any()) } returns mapOf(repos.first() to HubImageRepo(repos.first(), 14_900, null, emptyList(), 11))
        try {
            vm.loadCatalogStats()
            runCurrent()
            coVerify { hub.stats(match { it.toSet() == repos.toSet() }) }
            assertEquals(14_900L, vm.catalogStats.value.getValue(repos.first()).downloads)
        } finally { stop(vm) }
    }
}
