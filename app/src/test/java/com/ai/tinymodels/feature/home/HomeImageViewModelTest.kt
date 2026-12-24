package com.ai.tinymodels.feature.home

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.feature.imagegen.ImageDeviceSnapshot
import com.ai.tinymodels.feature.imagegen.imageDeviceSnapshot
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeImageViewModelTest {
    private val models = mockk<ImageModelRepository>()
    private val context = mockk<Context>(relaxed = true)
    private val installed = MutableStateFlow(emptyList<ImageModel>())
    private val idle = ImageModelDownloadStatus(ImageModelDownloadPhase.IDLE, 0, 100, 0)
    private val statuses = ImageModelCatalog.entries.associate { it.id to MutableStateFlow(idle) }
    private val best = ImageModelCatalog.DREAMSHAPER_LCM_ID

    private fun TestScope.start(): HomeImageViewModel {
        val test = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(test)
        mockkStatic("com.ai.tinymodels.feature.imagegen.ImageDeviceProbeKt")
        every { context.imageDeviceSnapshot() } returns ImageDeviceSnapshot(7600, 4000, 64L shl 30, true, false, 0)
        every { models.observeModels() } returns installed
        every { models.observeDownloadStatus(any()) } answers { statuses.getValue(firstArg()) }
        coEvery { models.download(any(), any()) } returns Unit
        coEvery { models.pauseDownload(any()) } returns Unit
        coEvery { models.cancelDownload(any()) } returns Unit
        val vm = HomeImageViewModel(context, models, object : DispatcherProvider {
            override val main = test
            override val io = test
            override val default = test
        })
        backgroundScope.launch(test) { vm.models.collect {} }
        backgroundScope.launch(test) { vm.downloads.collect {} }
        runCurrent()
        return vm
    }

    private fun run(block: suspend TestScope.(HomeImageViewModel) -> Unit) = runTest {
        val vm = start()
        try { block(vm) } finally { vm.viewModelScope.cancel(); runCurrent() }
    }

    @After fun clear() { Dispatchers.resetMain(); unmockkAll() }

    @Test
    fun `the phone gets its recommendation and nothing is downloading at first`() = run { vm ->
        assertEquals(best, vm.models.value?.recommended?.manifest?.id)
        assertNull(vm.downloads.value.activeId)
    }

    @Test
    fun `a download needs the accepted licence and is then the one shown`() = run { vm ->
        val choice = vm.choice(best)!!
        vm.download(choice)
        runCurrent()
        coVerify(exactly = 1) { models.download(best, choice.license.id) }
        statuses.getValue(best).value = ImageModelDownloadStatus(ImageModelDownloadPhase.DOWNLOADING, 42, 100, 0)
        runCurrent()
        assertEquals(best, vm.downloads.value.activeId)
        assertEquals(DownloadStatus.DOWNLOADING, vm.downloads.value.of(best).status)
        assertEquals(DownloadStatus.IDLE, vm.downloads.value.of(ImageModelCatalog.SDXS_ID).status)
    }

    @Test
    fun `it can be paused and cancelled`() = run { vm ->
        vm.pause(best); vm.cancel(best)
        runCurrent()
        coVerify { models.pauseDownload(best); models.cancelDownload(best) }
    }

    @Test
    fun `a finished model is marked as here and no longer active`() = run { vm ->
        installed.value = listOf(ImageModel(ImageModelCatalog.find(best)!!, 1))
        statuses.getValue(best).value = ImageModelDownloadStatus(ImageModelDownloadPhase.COMPLETE, 100, 100, 0)
        runCurrent()
        assertTrue(vm.models.value!!.recommended!!.installed)
        assertNull(vm.downloads.value.activeId)
        assertEquals(DownloadStatus.COMPLETED, vm.downloads.value.of(best).status)
    }

    @Test
    fun `a failed start is told once and does not crash Home`() = run { vm ->
        coEvery { models.download(any(), any()) } throws IllegalStateException("no work manager")
        vm.download(vm.choice(best)!!)
        runCurrent()
        assertTrue(vm.failed.value)
        vm.errorShown()
        assertTrue(!vm.failed.value)
    }
}
