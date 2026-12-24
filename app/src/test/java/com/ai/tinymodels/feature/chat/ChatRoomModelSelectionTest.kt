package com.ai.tinymodels.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatRoomModelSelectionTest {
    @Test
    fun `new chat resolves the exact chosen file even when the same model is loaded`() {
        val modelId = "org/model"
        val fileName = "model Q4.gguf"
        val model = DownloadedModel(modelId, null, null, null, "/tmp", 0L)
        val models = mockk<ModelRepository> {
            every { observeDownloadedModels() } returns flowOf(listOf(model))
            every { observeDownloadedFiles() } returns flowOf(emptyList())
            coEvery { getDownloadedModel(modelId) } returns model
            coEvery { getModelFile(modelId, fileName) } returns null
        }
        val appSettings = AppSettings(autoLoadLastModel = false)
        val settingsRepository = mockk<SettingsRepository> {
            every { settings } returns MutableStateFlow(appSettings)
            coEvery { getSettings() } returns appSettings
        }
        val modelManager = mockk<ModelManager> {
            every { loadedModelId } returns modelId
            every { engineState } returns MutableStateFlow(ModelManager.EngineState.Idle)
        }
        val chats = mockk<ChatRepository> {
            every { observeChatSummaries() } returns flowOf(emptyList())
        }
        val arguments = SavedStateHandle(
            mapOf("chatId" to "new", "preferredModelId" to modelId, "preferredFileName" to fileName)
        )
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val viewModel = ChatViewModel(
                arguments, modelManager, chats, models, settingsRepository,
                mockk(), mockk(), mockk(relaxed = true), mockk(),
                com.ai.tinymodels.feature.chat.tools.ChatToolbox(
                    com.ai.tinymodels.data.skills.SkillRepository(
                        java.nio.file.Files.createTempDirectory("skills").toFile(), kotlinx.coroutines.Dispatchers.Unconfined
                    ),
                    mockk(relaxed = true)
                ),
                mockk(relaxed = true) {
                    every { documents } returns flowOf(emptyList())
                    every { searchModel } returns flowOf(com.ai.tinymodels.data.addons.AddOnState.Missing)
                    every { forChat(any()) } returns flowOf(emptyList())
                }
            )
            try {
                coVerify(timeout = 2_000) { models.getModelFile(modelId, fileName) }
                coVerify(exactly = 0) { models.getDownloadedFileForModel(modelId) }
            } finally {
                viewModel.viewModelScope.cancel()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
