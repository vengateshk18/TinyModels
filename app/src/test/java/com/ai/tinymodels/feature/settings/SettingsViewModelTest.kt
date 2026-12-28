package com.ai.tinymodels.feature.settings

import android.net.Uri
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.AppLocaleStore
import com.ai.tinymodels.core.common.fakeStringContext
import com.ai.tinymodels.core.play.AppUpdateChecker
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.ChatWallpaper
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.FontChoice
import com.ai.tinymodels.domain.model.ModelDetails
import com.ai.tinymodels.domain.model.ModelSummary
import com.ai.tinymodels.domain.model.SearchProvider
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Feature tests for [SettingsViewModel]: import reporting, HF token
 * management and chat-history clearing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @Test
    fun settingsSupportsSavingChatWallpaper() {
        val source = java.io.File("src/main/java/com/ai/tinymodels/feature/settings/SettingsViewModel.kt")
        assertTrue(source.readText().contains("fun setChatWallpaper(wallpaper: ChatWallpaper)"))
    }

    private val settingsRepo = FakeSettingsRepository()
    private val imageModels = mockk<com.ai.tinymodels.data.imagegen.ImageModelRepository> {
        io.mockk.coEvery { importIfRecognized(any(), any(), any()) } returns null
    }
    private val modelRepo = FakeImportModelRepository()
    private val appUpdateChecker = FakeAppUpdateChecker()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val context = fakeStringContext()

    /** Real store over a mocked Context — the language preference has no bearing here. */
    private val appLocaleStore = AppLocaleStore(context)

    private fun vm(repository: SettingsRepository = settingsRepo) =
        SettingsViewModel(context, appLocaleStore, repository, appUpdateChecker,
            com.ai.tinymodels.feature.models.LocalModelImporter(context, imageModels, modelRepo))

    private fun wallpaperVm(
        read: suspend () -> AppSettings = { settingsRepo.settingsFlow.value },
        write: suspend (ChatWallpaper) -> Unit
    ) = vm(object : SettingsRepository by settingsRepo {
        override suspend fun setChatWallpaper(wallpaper: ChatWallpaper) = write(wallpaper)
        override suspend fun getSettings() = read()
    })

    @Test
    fun earnedSpecialWallpaperIsUnlockedAndObserved() = runTest {
        val viewModel = vm()
        viewModel.unlockSpecialWallpaper(ChatWallpaper.GALAXY)
        advanceUntilIdle()
        assertEquals(ChatWallpaper.GALAXY, viewModel.settings.value.chatWallpaper)
        assertEquals(ChatWallpaperSaveState.Idle, viewModel.chatWallpaperSaveState.value)
    }

    @Test
    fun wallpaperWriteIsSingleFlightAndDoesNotChangeTheme() = runTest {
        val original = AppSettings(themeMode = ThemeMode.LIGHT, appTheme = AppTheme.NORD, useDynamicColor = true)
        settingsRepo.settingsFlow.value = original
        val gate = CompletableDeferred<Unit>()
        val writes = mutableListOf<ChatWallpaper>()
        val viewModel = wallpaperVm {
            writes += it
            gate.await()
            settingsRepo.setChatWallpaper(it)
        }

        viewModel.setChatWallpaper(ChatWallpaper.ORBITS)
        viewModel.setChatWallpaper(ChatWallpaper.BOTANY)
        viewModel.clearChatWallpaperSaveFailure()
        advanceTimeBy(6_000) // The timeout applies after the write, not during it.
        assertEquals(ChatWallpaperSaveState.Saving, viewModel.chatWallpaperSaveState.value)
        assertEquals(listOf(ChatWallpaper.ORBITS), writes)
        assertEquals(original, viewModel.settings.value)

        gate.complete(Unit)
        runCurrent()
        assertEquals(original.copy(chatWallpaper = ChatWallpaper.ORBITS), viewModel.settings.value)
        assertTrue(settingsRepo.themeWrites.isEmpty())
        assertEquals(ChatWallpaperSaveState.Idle, viewModel.chatWallpaperSaveState.value)
        viewModel.setChatWallpaper(ChatWallpaper.ORBITS)
        assertEquals(1, writes.size)
    }

    @Test
    fun wallpaperWriteFailureKeepsSavedChoiceAndCanRetry() = runTest {
        settingsRepo.settingsFlow.value = AppSettings(chatWallpaper = ChatWallpaper.ORBITS)
        var attempts = 0
        val viewModel = wallpaperVm {
            if (++attempts == 1) throw IOException("Storage full")
            settingsRepo.setChatWallpaper(it)
        }
        viewModel.setChatWallpaper(ChatWallpaper.PLAIN)
        runCurrent()
        assertEquals(ChatWallpaperSaveState.Failed, viewModel.chatWallpaperSaveState.value)
        assertEquals(ChatWallpaper.ORBITS, viewModel.settings.value.chatWallpaper)

        viewModel.setChatWallpaper(ChatWallpaper.PLAIN)
        runCurrent()
        assertEquals(ChatWallpaperSaveState.Idle, viewModel.chatWallpaperSaveState.value)
        assertEquals(ChatWallpaper.PLAIN, viewModel.settings.value.chatWallpaper)
        assertEquals(2, attempts)
    }

    @Test
    fun savingWaitsForTheSavedValueOrRecoversOnTimeout() = runTest {
        var reads = 0
        var writes = 0
        val viewModel = wallpaperVm(read = { reads++; settingsRepo.settingsFlow.value }) { writes++ }
        viewModel.setChatWallpaper(ChatWallpaper.ORBITS)
        runCurrent()
        assertEquals(ChatWallpaperSaveState.Saving, viewModel.chatWallpaperSaveState.value)
        settingsRepo.setChatWallpaper(ChatWallpaper.ORBITS)
        runCurrent()
        assertEquals(ChatWallpaperSaveState.Idle, viewModel.chatWallpaperSaveState.value)
        assertEquals(0, reads)

        viewModel.setChatWallpaper(ChatWallpaper.PLAIN)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(ChatWallpaperSaveState.Failed, viewModel.chatWallpaperSaveState.value)
        assertEquals(ChatWallpaper.ORBITS, viewModel.settings.value.chatWallpaper)
        assertEquals(1, reads)
        assertEquals(2, writes)
        viewModel.clearChatWallpaperSaveFailure()
        assertEquals(ChatWallpaperSaveState.Idle, viewModel.chatWallpaperSaveState.value)
    }

    @Test
    fun successfulReadAfterTimeoutReconcilesThePickerWithoutASecondWrite() = runTest {
        var reads = 0
        var writes = 0
        val viewModel = wallpaperVm(read = { reads++; AppSettings(chatWallpaper = ChatWallpaper.ORBITS) }) {
            writes++
        }
        viewModel.setChatWallpaper(ChatWallpaper.ORBITS)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(ChatWallpaperSaveState.Idle, viewModel.chatWallpaperSaveState.value)
        assertEquals(ChatWallpaper.ORBITS, viewModel.settings.value.chatWallpaper)
        assertEquals(1, reads)
        assertEquals(1, writes)
    }

    private suspend fun awaitResult(viewModel: SettingsViewModel): String {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            viewModel.clearResult.value?.let { return it }
            delay(50)
        }
        error("Timed out waiting for clearResult")
    }

    private suspend fun awaitImportToast(viewModel: SettingsViewModel): String {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            viewModel.importToast.value?.let { return it }
            delay(50)
        }
        error("Timed out waiting for importToast")
    }

    private suspend fun awaitProgress(viewModel: SettingsViewModel, percent: Int) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            if (viewModel.importProgress.value?.percent == percent) return
            delay(10)
        }
        error("Timed out waiting for import progress $percent%")
    }

    @Test
    fun `settings reflects current repo value immediately`() {
        settingsRepo.settingsFlow.value = AppSettings(
            themeMode = ThemeMode.LIGHT,
            useDynamicColor = false
        )
        val viewModel = vm()

        assertEquals(ThemeMode.LIGHT, viewModel.settings.value.themeMode)
        assertEquals(false, viewModel.settings.value.useDynamicColor)
    }

    @Test
    fun `import success reports model id as toast`() = runBlocking {
        modelRepo.importResult = AppResult.Success(
            DownloadedModel("a/b", null, null, null, "/tmp", 0L)
        )
        val viewModel = vm()

        viewModel.importModel(mockk<Uri>())
        assertEquals(
            "${R.string.settings_model_imported}(a/b)",
            awaitImportToast(viewModel)
        )
        assertNull(viewModel.clearResult.value)
    }

    @Test
    fun recognizedImageGoesToImageLibraryAndNeverToChatImporter() = runBlocking {
        val model = com.ai.tinymodels.core.imagegen.ImageModelCatalog.entries.first()
        io.mockk.coEvery { imageModels.importIfRecognized(any(), true, any()) } returns
            com.ai.tinymodels.core.imagegen.ImageModel(model, 1L)
        val vm = vm()
        vm.importModel(mockk<Uri>())
        assertEquals("${R.string.settings_model_imported}(${context.getString(model.displayNameRes)})", awaitImportToast(vm))
        assertEquals(0, modelRepo.importCalls)
    }

    @Test
    fun invalidKnownImageDoesNotFallBackToChat() = runBlocking {
        io.mockk.coEvery { imageModels.importIfRecognized(any(), any(), any()) } throws
            com.ai.tinymodels.data.imagegen.ImageModelTransferException(com.ai.tinymodels.data.imagegen.ImageModelTransferIssue.INVALID_FILE)
        val vm = vm()
        vm.importModel(mockk<Uri>())
        assertEquals(context.getString(R.string.image_studio_download_invalid), awaitImportToast(vm))
        assertEquals(0, modelRepo.importCalls)
    }

    @Test
    fun `import failure reports error as toast`() = runBlocking {
        modelRepo.importResult = AppResult.Error(AppError.Unknown("bad file"))
        val viewModel = vm()

        viewModel.importModel(mockk<Uri>())
        assertTrue(awaitImportToast(viewModel).startsWith(R.string.settings_import_failed.toString()))
        assertNull(viewModel.clearResult.value)
    }

    @Test
    fun `consumeImportToast clears import message`() = runBlocking {
        modelRepo.importResult = AppResult.Error(AppError.Unknown("bad file"))
        val viewModel = vm()

        viewModel.importModel(mockk<Uri>())
        awaitImportToast(viewModel)
        viewModel.consumeImportToast()
        assertNull(viewModel.importToast.value)
    }

    @Test
    fun `import reports live progress and clears it when finished`() = runBlocking {
        modelRepo.importResult = AppResult.Success(
            DownloadedModel("a/b", null, null, null, "/tmp", 0L)
        )
        modelRepo.progressUpdates = listOf(50L to 100L)
        val gate = CompletableDeferred<Unit>()
        modelRepo.progressGate = gate
        val viewModel = vm()

        viewModel.importModel(mockk<Uri>())
        // The fake blocks after reporting progress, so live state is observable.
        awaitProgress(viewModel, percent = 50)
        assertEquals(50, viewModel.importProgress.value?.percent)
        assertTrue(viewModel.isImporting.value)

        gate.complete(Unit)
        awaitImportToast(viewModel)
        assertNull(viewModel.importProgress.value)
        assertEquals(false, viewModel.isImporting.value)
    }

    @Test
    fun `saving token reports saved and persists`() = runBlocking {
        val viewModel = vm()

        viewModel.setHuggingFaceToken("hf_test123")
        assertEquals(R.string.settings_token_saved.toString(), awaitResult(viewModel))
        assertEquals("hf_test123", settingsRepo.savedToken)
    }

    @Test
    fun `clearing token reports removed`() = runBlocking {
        val viewModel = vm()

        viewModel.setHuggingFaceToken(null)
        assertEquals(R.string.settings_token_removed.toString(), awaitResult(viewModel))
        assertNull(settingsRepo.savedToken)
    }

    @Test
    fun `selecting app theme disables dynamic color`() = runBlocking {
        settingsRepo.settingsFlow.value = AppSettings(useDynamicColor = true)
        val viewModel = vm()

        viewModel.setAppTheme(AppTheme.DRACULA).join()

        assertEquals(AppTheme.DRACULA, settingsRepo.settingsFlow.value.appTheme)
        assertEquals(false, settingsRepo.settingsFlow.value.useDynamicColor)
        assertEquals(
            listOf(AppTheme.DRACULA to false),
            settingsRepo.themeWrites
        )
    }

    @Test
    fun `choosing the previously saved palette also disables wallpaper colors`() = runBlocking {
        settingsRepo.settingsFlow.value = AppSettings(appTheme = AppTheme.NORD, useDynamicColor = true)
        val viewModel = vm()

        viewModel.setAppTheme(AppTheme.NORD).join()

        assertEquals(listOf(AppTheme.NORD to false), settingsRepo.themeWrites)
        viewModel.setDynamicColor(true).join()
        assertEquals(AppTheme.NORD to true, settingsRepo.themeWrites.last())
    }

    @Test
    fun `show thinking toggle persists without changing model thinking`() = runBlocking {
        settingsRepo.settingsFlow.value = AppSettings(
            thinkingMode = ThinkingMode.ANSWER_ONLY,
            showThinking = false
        )
        val viewModel = vm()

        viewModel.setShowThinking(true)
        delay(50)

        assertTrue(settingsRepo.settingsFlow.value.showThinking)
        assertEquals(ThinkingMode.ANSWER_ONLY, settingsRepo.settingsFlow.value.thinkingMode)
    }

    @Test
    fun `model thinking toggle persists without changing show thinking`() = runBlocking {
        settingsRepo.settingsFlow.value = AppSettings(
            thinkingMode = ThinkingMode.ANSWER_ONLY,
            showThinking = false
        )
        val viewModel = vm()

        viewModel.setThinkingMode(ThinkingMode.THINKING)
        delay(50)

        assertEquals(ThinkingMode.THINKING, settingsRepo.settingsFlow.value.thinkingMode)
        assertEquals(false, settingsRepo.settingsFlow.value.showThinking)
    }
}

private class FakeAppUpdateChecker : AppUpdateChecker {
    var availableUpdate: AppUpdateInfo? = null
    override suspend fun getAvailableUpdate(): AppUpdateInfo? = availableUpdate
    override fun startFlexibleUpdate(
        activity: android.app.Activity,
        appUpdateInfo: AppUpdateInfo,
        launcher: androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest>
    ): Boolean = false
}

/** SettingsRepository fake with in-memory settings + token. */
private class FakeSettingsRepository : SettingsRepository {
    val settingsFlow = MutableStateFlow(AppSettings())
    val themeWrites = mutableListOf<Pair<AppTheme, Boolean>>()
    val tokenFlow = MutableStateFlow<String?>(null)
    var savedToken: String? = null

    override val settings: Flow<AppSettings> = settingsFlow
    override val dailyReminders = kotlinx.coroutines.flow.flowOf(com.ai.tinymodels.domain.daily.DailyReminders())
    override suspend fun setReplyLanguage(tag: String) {
        settingsFlow.value = settingsFlow.value.copy(replyLanguage = tag)
    }
    override suspend fun setVoicePreferences(voice: com.ai.tinymodels.domain.voice.VoicePreferences) {
        settingsFlow.value = settingsFlow.value.copy(voice = voice)
    }
    override suspend fun setTiny(look: com.ai.tinymodels.domain.model.TinyLook) {
        settingsFlow.value = settingsFlow.value.copy(tiny = look)
    }
    override suspend fun setDigestTime(time: com.ai.tinymodels.domain.daily.DigestTime) {
        settingsFlow.value = settingsFlow.value.copy(digestTime = time)
    }
    override suspend fun setChallengeReminderEnabled(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(challengeReminderEnabled = enabled)
    }
    override val huggingFaceToken: Flow<String?> = tokenFlow

    override suspend fun getSettings(): AppSettings = settingsFlow.value
    override suspend fun getHuggingFaceToken(): String? = savedToken
    override suspend fun setHuggingFaceToken(token: String?) {
        savedToken = token
        tokenFlow.value = token
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        settingsFlow.value = settingsFlow.value.copy(themeMode = mode)
    }
    override suspend fun setAppTheme(theme: AppTheme, useDynamicColor: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(appTheme = theme, useDynamicColor = useDynamicColor)
        themeWrites.add(theme to useDynamicColor)
    }
    override suspend fun setDynamicColor(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(useDynamicColor = enabled)
        themeWrites.add(settingsFlow.value.appTheme to enabled)
    }
    override suspend fun unlockSpecialWallpaper(wallpaper: ChatWallpaper) = setChatWallpaper(wallpaper)
    override suspend fun setChatWallpaper(wallpaper: ChatWallpaper) {
        settingsFlow.value = settingsFlow.value.copy(chatWallpaper = wallpaper)
    }
    override suspend fun setFontChoice(choice: FontChoice) {
        settingsFlow.value = settingsFlow.value.copy(fontChoice = choice)
    }
    override suspend fun setFontScale(scale: Float) {
        settingsFlow.value = settingsFlow.value.copy(fontScale = scale)
    }
    override suspend fun setImagePreferVulkan(enabled: Boolean) { settingsFlow.value = settingsFlow.value.copy(imagePreferVulkan = enabled) }
    override suspend fun setDefaultBackend(backend: BackendPreference) {
        settingsFlow.value = settingsFlow.value.copy(defaultBackend = backend)
    }
    override suspend fun setWebSearchMode(mode: com.ai.tinymodels.domain.model.WebSearchMode) {
        settingsFlow.value = settingsFlow.value.copy(webSearchEnabled = mode.enabled, webSearchAlways = mode.always)
    }

    override suspend fun setWebSearchEnabled(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(webSearchEnabled = enabled)
    }
    override suspend fun setSearchProvider(provider: SearchProvider) {
        settingsFlow.value = settingsFlow.value.copy(searchProvider = provider)
    }
    override suspend fun setSearchApiKey(key: String) {
        settingsFlow.value = settingsFlow.value.copy(searchApiKey = key)
    }
    override suspend fun setSearxngUrl(url: String) {
        settingsFlow.value = settingsFlow.value.copy(searxngUrl = url)
    }
    override suspend fun setWebReaderFallback(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(webReaderFallback = enabled)
    }
    override suspend fun setWebSearchAlways(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(webSearchAlways = enabled)
    }
    override suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(wifiOnlyDownloads = enabled)
    }
    override suspend fun setAutoLoadLastModel(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(autoLoadLastModel = enabled)
    }
    override suspend fun setKeepScreenOn(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(keepScreenOn = enabled)
    }
    override suspend fun setShowTokenCounts(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(showTokenCounts = enabled)
    }
    override suspend fun setThinkingMode(mode: com.ai.tinymodels.domain.model.ThinkingMode) {
        settingsFlow.value = settingsFlow.value.copy(thinkingMode = mode)
    }
    override suspend fun setShowThinking(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(showThinking = enabled)
    }
    override suspend fun setOnboardingCompleted(completed: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(onboardingCompleted = completed)
    }
    override suspend fun setDiscoverDigestEnabled(enabled: Boolean) {
        settingsFlow.value = settingsFlow.value.copy(discoverDigestEnabled = enabled)
    }
    override suspend fun setDiscoverFollows(follows: com.ai.tinymodels.domain.model.DiscoverFollows) {
        settingsFlow.value = settingsFlow.value.copy(discoverFollows = follows)
    }
    override suspend fun getLastUsedModelId(): String? = null

    override fun observeLastUsedModelId() = kotlinx.coroutines.flow.flowOf<String?>(null)
    override suspend fun setLastUsedModelId(modelId: String) {}
}

/** ModelRepository fake with a configurable import result. */
private class FakeImportModelRepository : ModelRepository {
    var importCalls = 0
    var importResult: AppResult<DownloadedModel> =
        AppResult.Error(AppError.Unknown("not stubbed"))
    var progressUpdates: List<Pair<Long, Long>> = emptyList()

    /** When set, [importModel] suspends after reporting progress until completed. */
    var progressGate: CompletableDeferred<Unit>? = null

    override suspend fun importModel(
        sourceUri: Uri,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit
    ): AppResult<DownloadedModel> {
        importCalls++
        progressUpdates.forEach { (copied, total) -> onProgress(copied, total) }
        progressGate?.await()
        return importResult
    }

    
    
    override suspend fun getBrowseCollections(): com.ai.tinymodels.core.common.AppResult<List<com.ai.tinymodels.domain.model.ModelCollection>> =
        com.ai.tinymodels.core.common.AppResult.Success(emptyList())

    override suspend fun getCollectionModels(
        slug: String
    ): com.ai.tinymodels.core.common.AppResult<com.ai.tinymodels.domain.model.ModelCollectionDetail> =
        com.ai.tinymodels.core.common.AppResult.Error(com.ai.tinymodels.core.common.AppError.Unknown("not stubbed"))

    override suspend fun getCollectionsPage(
        page: Int
    ): com.ai.tinymodels.core.common.AppResult<com.ai.tinymodels.domain.model.CollectionsPage> =
        com.ai.tinymodels.core.common.AppResult.Error(com.ai.tinymodels.core.common.AppError.Unknown("not stubbed"))

    override suspend fun verifyCollection(collection: com.ai.tinymodels.domain.model.ModelCollection): Boolean? = null

    override fun observeDownloadedModels(): Flow<List<DownloadedModel>> =
        MutableStateFlow(emptyList())

    override suspend fun listModels(
        search: String?,
        filter: com.ai.tinymodels.domain.model.ModelFilter,
        feed: com.ai.tinymodels.domain.model.ModelFeed,
        tag: String?,
        limit: Int
    ): AppResult<com.ai.tinymodels.domain.model.CatalogPage> =
        AppResult.Success(com.ai.tinymodels.domain.model.CatalogPage(emptyList(), false))
    override suspend fun getModelTagTypes(): AppResult<Map<String, List<String>>> = AppResult.Success(emptyMap())
    override suspend fun getModelFileSizes(modelId: String): AppResult<Map<String, Long>> = AppResult.Success(emptyMap())
    override suspend fun getModelDetails(modelId: String): AppResult<ModelDetails> =
        throw NotImplementedError()
    override suspend fun getDownloadedModel(modelId: String): DownloadedModel? = null
    override suspend fun deleteDownloadedModel(modelId: String) {}
    override fun observeModelFiles(modelId: String): Flow<List<DownloadedModelFile>> =
        MutableStateFlow(emptyList())
    override fun observeDownloadedFiles(): Flow<List<DownloadedModelFile>> =
        MutableStateFlow(emptyList())
    override fun observePausedFiles(): Flow<List<DownloadedModelFile>> =
        MutableStateFlow(emptyList())
    override fun observeUnfinishedFiles(): Flow<List<DownloadedModelFile>> =
        MutableStateFlow(emptyList())
    override suspend fun getModelFile(modelId: String, fileName: String): DownloadedModelFile? = null
    override suspend fun getDownloadedFileForModel(modelId: String): DownloadedModelFile? = null
    override suspend fun getLastDownloadedModel(): DownloadedModel? = null
    override suspend fun preRegisterModel(model: ModelDetails) {}
    override suspend fun updateFileStatus(
        modelId: String,
        fileName: String,
        status: FileDownloadStatus,
        sizeBytes: Long?,
        localPath: String?,
        error: String?
    ) {}
    override suspend fun deleteModelFile(modelId: String, fileName: String) {}
    override suspend fun exportModelFile(
        modelId: String,
        fileName: String,
        destinationUri: Uri
    ): AppResult<Uri> = AppResult.Error(AppError.Unknown("not stubbed"))
}
