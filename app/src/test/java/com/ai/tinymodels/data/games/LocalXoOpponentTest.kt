package com.ai.tinymodels.data.games

import android.content.Context
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DefaultDispatcherProvider
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.core.inference.runtime.ChatSession
import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.core.inference.runtime.RuntimeRegistry
import com.ai.tinymodels.core.inference.runtime.SessionRequest
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.games.GameTurnProgress
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.LoadedModel
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.feature.server.ServerDispatch
import com.ai.tinymodels.feature.server.ServerModel
import com.ai.tinymodels.feature.server.ServerRoute
import com.ai.tinymodels.feature.server.ServerTurnQueue
import com.ai.tinymodels.feature.server.ServerTurnSource
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalXoOpponentTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test fun `game picker cannot outlive server ownership`() {
        val main = File("src/main/java/com/ai/tinymodels")
        val setup = main.resolve("feature/games/GameSetupKit.kt").readText()
        org.junit.Assert.assertTrue("The picker must not outlive server ownership", "showPicker && !server.managed" in setup)
    }

    @Test
    fun `switching opponents releases the previous runtime before loading the selected file`() = runTest {
        val file = folder.newFile("gemma-4-E2B-it.litertlm")
        val model = GameModelFile("google/model", file.name)
        val settings = AppSettings()
        val models = mockk<ModelRepository> {
            coEvery { getModelFile(model.modelId, model.fileName) } returns DownloadedModelFile(
                model.modelId, model.fileName, FileDownloadStatus.DOWNLOADED, 0, file.parent, null
            )
        }
        val context = mockk<Context> { every { cacheDir } returns folder.root }
        val engine = spyk(ModelManager(context, DefaultDispatcherProvider(), RuntimeRegistry(emptyList()))).apply {
            coEvery { unloadModel() } returns Unit
            coEvery { loadModel(model.modelId, file, settings.defaultBackend, any(), any(), chatOwner = null, onProgress = any()) } returns
                AppResult.Success(LoadedModel(model.modelId, settings.defaultBackend, 1024))
        }
        val settingsRepo = mockk<SettingsRepository> { coEvery { getSettings() } returns settings }
        LocalXoOpponent(models, settingsRepo, engine, DefaultDispatcherProvider()).load(model) {}

        coVerifyOrder {
            engine.hasLoadedFile(file)
            engine.unloadModel()
            engine.loadModel(model.modelId, file, settings.defaultBackend, any(), any(), chatOwner = null, onProgress = any())
        }
    }

    @Test fun `queued game uses the newly dispatched model without loading retaining or unloading it`() = runTest {
        val stale = GameModelFile("old/remembered", "missing.gguf")
        fun server(id: String): ServerModel {
            val file = folder.newFile("$id.gguf")
            return ServerModel(
                DownloadedModelFile(id, file.name, FileDownloadStatus.DOWNLOADED, 0, file.parent, null),
                file.absolutePath,
            )
        }
        val a = server("one")
        val b = server("two")
        val owner = Any()
        val queue = ServerTurnQueue()
        val changing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val route = ServerRoute(owner, a, queue) {
            changing.complete(Unit)
            release.await()
        }
        val models = mockk<ModelRepository>()
        val settings = mockk<SettingsRepository>()
        val session = mockk<ChatSession> {
            every { send("this board", emptyList()) } returns flowOf(ChatStreamChunk.fromAnswer("MOVE 1"))
        }
        val engine = mockk<ModelManager> {
            every { activeMaxNumTokens } returns 2048
            coEvery { withSession<String>(any(), File(b.path), any()) } coAnswers {
                val request = firstArg<SessionRequest>()
                assertEquals("two", request.modelName)
                assertEquals(true, request.history.isEmpty())
                // Moves ask for "Move:" plus a one-line "Why:", so the system prompt must not forbid it.
                assertEquals("Follow the reply format exactly. Keep the Why line to one short sentence.",
                    request.systemInstruction)
                thirdArg<suspend (ChatSession) -> String>()(session)
            }
        }
        val opponent = LocalXoOpponent(models, settings, engine, DefaultDispatcherProvider())
        ServerDispatch.install(route)
        try {
            val holding = launch(start = CoroutineStart.UNDISPATCHED) {
                queue.run(ServerTurnSource.API) {
                    route.select(b)
                }
            }
            changing.await()
            assertEquals(null, ServerDispatch.state.value?.model) // Switching, not stopped.
            opponent.retainModelFor(currentCoroutineContext()[Job]!!)
            var progress = 0f
            opponent.load(stale) { progress = it }
            assertEquals(1f, progress, 0f)
            val admitted = CompletableDeferred<Unit>()
            val status = GameTurnProgress { waiting ->
                if (waiting) admitted.complete(Unit)
            }
            val game = async(status, start = CoroutineStart.UNDISPATCHED) {
                opponent.respond(stale, "this board", false)
            }
            admitted.await()
            release.complete(Unit)
            holding.join()
            assertEquals("MOVE 1", game.await())
            verify { models wasNot Called }
            verify { settings wasNot Called }
            coVerify(exactly = 0) { engine.unloadModel() }
            coVerify(exactly = 0) { engine.retainTextWork(any()) }
        } finally {
            release.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    @Test
    fun `a board recap does not end generation before the actual move`() = runTest {
        val file = folder.newFile("gemma-4-E2B-it.litertlm")
        val model = GameModelFile("google/model", file.name)
        val intro = "The current board state is:\n"
        val answer = intro + "1 | 2 | 3\n4 | X | 6\n7 | 8 | 9\n\nMOVE 1"
        val session = mockk<ChatSession> {
            every { send("board", emptyList()) } returns flowOf(
                ChatStreamChunk.fromAnswer(intro),
                ChatStreamChunk.fromAnswer(answer)
            )
        }
        val engine = mockk<ModelManager> {
            every { activeMaxNumTokens } returns 1024
            coEvery { withSession<String>(any(), file, any()) } coAnswers {
                thirdArg<suspend (ChatSession) -> String>()(session)
            }
        }
        val models = mockk<ModelRepository> {
            coEvery { getModelFile(model.modelId, model.fileName) } returns DownloadedModelFile(
                model.modelId, model.fileName, FileDownloadStatus.DOWNLOADED, 0, file.parent, null
            )
        }
        val opponent = LocalXoOpponent(models, mockk<SettingsRepository>(), engine, DefaultDispatcherProvider())

        assertEquals(answer, opponent.respond(model, "board", analysis = false))
    }
}
