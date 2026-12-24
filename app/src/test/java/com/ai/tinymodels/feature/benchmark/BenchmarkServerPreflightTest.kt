package com.ai.tinymodels.feature.benchmark

import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.fakeStringContext
import com.ai.tinymodels.core.inference.BenchmarkRunner
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.feature.benchmark.model.BenchmarkUiState
import com.ai.tinymodels.feature.server.ServerDispatch
import com.ai.tinymodels.feature.server.ServerModel
import com.ai.tinymodels.feature.server.ServerRoute
import com.ai.tinymodels.feature.server.ServerTurnQueue
import com.ai.tinymodels.feature.server.ServerTurnSource
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BenchmarkServerPreflightTest {
    private val dispatcher = StandardTestDispatcher()
    private val dispatchers = object : DispatcherProvider {
        override val main = dispatcher
        override val default = dispatcher
        override val io = dispatcher
    }
    private val file = DownloadedModelFile("org/model", "weights.gguf", FileDownloadStatus.DOWNLOADED, 0, "/models", null)
    private val models = mockk<ModelRepository> { every { observeDownloadedFiles() } returns flowOf(listOf(file)) }
    private val native = mockk<ModelManager>()
    private val runner = mockk<BenchmarkRunner>()
    private fun viewModel() = BenchmarkViewModel(fakeStringContext(), native, models, mockk<SettingsRepository>(), runner, dispatchers)

    @Before fun before() { Dispatchers.setMain(dispatcher) }
    @After fun after() { Dispatchers.resetMain() }

    @Test fun runningServerRejectsBenchmarkBeforeAnyEngineWork() = runTest(dispatcher) {
        val queue = ServerTurnQueue()
        val route = ServerRoute(Any(), ServerModel(file, "/models/weights.gguf"), queue) { error("Unexpected switch") }
        val release = CompletableDeferred<Unit>()
        ServerDispatch.install(route)
        try {
            val api = launch { queue.run(ServerTurnSource.API) { release.await() } }
            val vm = viewModel()
            testScheduler.runCurrent()
            val before = ServerDispatch.state.value
            vm.runBenchmark()
            testScheduler.runCurrent()
            assertEquals(BenchmarkUiState.Failed(R.string.image_studio_stop_server.toString()), vm.uiState.value)
            assertEquals(ServerTurnSource.API, before?.active)
            assertEquals(before, ServerDispatch.state.value)
            assertEquals(true, api.isActive)
            verify { native wasNot Called; runner wasNot Called }
        } finally {
            release.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    @Test fun serverWinningReservationRaceLeavesEngineAndModelFileAlone() = runTest(dispatcher) {
        val vm = viewModel()
        testScheduler.runCurrent()
        coEvery { native.retainBenchmarkWork(any()) } returns false
        every { native.isAppServerReserved } returns true
        vm.runBenchmark()
        testScheduler.runCurrent()
        assertEquals(BenchmarkUiState.Failed(R.string.image_studio_stop_server.toString()), vm.uiState.value)
        coVerify(exactly = 0) { models.getDownloadedModel(any()); models.getModelFile(any(), any()); native.unloadModel() }
        verify { runner wasNot Called }
    }
}
