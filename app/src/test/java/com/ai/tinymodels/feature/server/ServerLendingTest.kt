package com.ai.tinymodels.feature.server

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerLendingTest {
    private val events = mutableListOf<String>()
    private val model = ServerModel(DownloadedModelFile("repo", "a.gguf", FileDownloadStatus.DOWNLOADED, 8, "/m", null, format = ModelFormat.GGUF), "/m/a.gguf")
    private var broken = false
    private fun route() = ServerRoute(
        Any(), model, ServerTurnQueue(), loan = EngineLoan(free = { events += "free"; true }, takeBack = { events += "back" })
    ) { if (broken) error("gone"); events += "load:${it.file.fileName}" }

    @Test fun `a picture borrows the engine and the model returns afterwards`() = runTest {
        val route = route()
        assertEquals("cat", route.picture({}) { events += "paint"; "cat" })
        assertEquals(listOf("free", "paint", "back", "load:a.gguf"), events)
        assertEquals(model, route.snapshot().model)
    }

    @Test fun `the model also returns when the picture fails`() = runTest {
        val route = route()
        assertTrue(runCatching { route.picture({}) { error("too hot") } }.exceptionOrNull()?.message == "too hot")
        assertEquals(listOf("free", "back", "load:a.gguf"), events)
    }

    @Test fun `a model that does not come back can be retried on the screen`() = runTest {
        val route = route()
        broken = true
        route.picture({}) { "cat" }
        assertNull(route.snapshot().model)
        assertTrue(route.snapshot().transition is ServerModelTransition.Failed)
    }

    @Test fun `a picture waits for the reply before it`() = runTest {
        val route = route()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val chat = launch { route.local(ServerTurnSource.CHAT, {}) { gate.await(); events += "reply" } }
        testScheduler.runCurrent()
        val picture = launch { route.picture({ if (it) events += "waiting" }) { events += "paint" } }
        testScheduler.runCurrent()
        assertEquals(listOf("waiting"), events)
        gate.complete(Unit)
        chat.join(); picture.join()
        assertEquals(listOf("waiting", "reply", "free", "paint", "back", "load:a.gguf"), events)
    }
}
