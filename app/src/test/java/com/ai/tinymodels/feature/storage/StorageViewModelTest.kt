package com.ai.tinymodels.feature.storage

import android.content.Context
import com.ai.tinymodels.core.database.ChatDao
import com.ai.tinymodels.core.database.ModelFileDao
import com.ai.tinymodels.domain.model.DiscoverFollows
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class StorageViewModelTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun resetStopsDiscoverDigestBeforeClearingFollowedInterests() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val context = mockk<Context> {
                every { filesDir } returns files.root
                every { getDatabasePath(any()) } returns files.root.resolve("test.db")
            }
            val modelFiles = mockk<ModelFileDao> { coEvery { getAll() } returns emptyList() }
            val chats = mockk<ChatDao>(relaxed = true) {
                every { observeChatSummaries() } returns flowOf(emptyList())
            }
            val models = mockk<ModelRepository> {
                every { observeDownloadedModels() } returns flowOf(emptyList())
            }
            val settings = mockk<SettingsRepository>(relaxUnitFun = true)
            val vm = StorageViewModel(
                context, modelFiles, chats, mockk(relaxed = true), models,
                mockk(relaxed = true), mockk(), settings
            )
            val loaded = vm.state.filterIsInstance<StorageUiState.Success>()
            withTimeout(5_000) { loaded.first() }

            vm.resetAppData()
            val result = withTimeout(5_000) { loaded.first { it.message != null } }

            assertEquals("App data reset", result.message)
            coVerifyOrder {
                settings.setDiscoverDigestEnabled(false)
                settings.setDiscoverFollows(DiscoverFollows())
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
