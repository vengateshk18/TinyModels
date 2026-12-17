package com.ai.tinymodels.data.games

import android.content.Context
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DefaultDispatcherProvider
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.core.inference.runtime.ChatSession
import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.core.inference.runtime.RuntimeRegistry
import com.ai.tinymodels.domain.games.GameModelFile
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.LoadedModel
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalXoOpponentTest {
    @get:Rule
    val folder = TemporaryFolder()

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
