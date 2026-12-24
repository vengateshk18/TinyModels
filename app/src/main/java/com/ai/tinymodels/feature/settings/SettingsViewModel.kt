package com.ai.tinymodels.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppLocaleStore
import com.ai.tinymodels.core.play.AppUpdateChecker
import com.ai.tinymodels.domain.daily.DigestTime
import com.ai.tinymodels.domain.model.AppLanguage
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.WebSearchMode
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.ChatWallpaper
import com.ai.tinymodels.domain.model.FontChoice
import com.ai.tinymodels.domain.model.DiscoverFollows
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.google.android.play.core.appupdate.AppUpdateInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import com.ai.tinymodels.feature.models.LocalModelImporter
import com.ai.tinymodels.feature.models.ModelImportProgress
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appLocaleStore: AppLocaleStore,
    private val settingsRepository: SettingsRepository,
    private val appUpdateChecker: AppUpdateChecker,
    private val localModelImporter: LocalModelImporter,
) : ViewModel() {

    /** Currently selected app language (drives the Appearance → Language row). */
    val language: StateFlow<AppLanguage> = appLocaleStore.language

    /** Stores the chosen language; the caller applies it to the running app. */
    fun setLanguage(language: AppLanguage) {
        appLocaleStore.set(language)
    }

    private val _settings = MutableStateFlow(
        (settingsRepository.settings as? StateFlow<AppSettings>)?.value ?: AppSettings()
    )
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _chatWallpaperSaveState = MutableStateFlow(ChatWallpaperSaveState.Idle)
    internal val chatWallpaperSaveState: StateFlow<ChatWallpaperSaveState> = _chatWallpaperSaveState.asStateFlow()

    fun setChatWallpaper(wallpaper: ChatWallpaper) =
        saveChatWallpaper(wallpaper) { settingsRepository.setChatWallpaper(wallpaper) }

    /** Called once a reward ad has been earned. */
    fun unlockSpecialWallpaper(wallpaper: ChatWallpaper) =
        saveChatWallpaper(wallpaper) { settingsRepository.unlockSpecialWallpaper(wallpaper) }

    private fun saveChatWallpaper(wallpaper: ChatWallpaper, write: suspend () -> Unit) {
        val previous = _chatWallpaperSaveState.value
        if (previous == ChatWallpaperSaveState.Saving || wallpaper == settings.value.chatWallpaper) return
        if (!_chatWallpaperSaveState.compareAndSet(previous, ChatWallpaperSaveState.Saving)) return

        viewModelScope.launch {
            var next = ChatWallpaperSaveState.Idle
            try {
                write()
                // A completed edit can precede the hot settings flow. Keep navigation and additional writes
                // disabled until we observe it; never repeat the write on timeout.
                val observed = withTimeoutOrNull(5_000) {
                    settings.first { it.chatWallpaper == wallpaper }
                }
                if (observed == null) {
                    val saved = settingsRepository.getSettings().chatWallpaper
                    _settings.value = settings.value.copy(chatWallpaper = saved)
                    if (saved != wallpaper) next = ChatWallpaperSaveState.Failed
                }
            } catch (_: IOException) {
                next = ChatWallpaperSaveState.Failed
            } finally {
                _chatWallpaperSaveState.value = next
            }
        }
    }

    fun clearChatWallpaperSaveFailure() {
        _chatWallpaperSaveState.compareAndSet(ChatWallpaperSaveState.Failed, ChatWallpaperSaveState.Idle)
    }

    /** Stored Hugging Face access token, or null when unset. */
    val huggingFaceToken: StateFlow<String?> = settingsRepository.huggingFaceToken
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _clearResult = MutableStateFlow<String?>(null)
    val clearResult: StateFlow<String?> = _clearResult.asStateFlow()

    /** Loading state for model import. */
    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _importProgress = MutableStateFlow<ModelImportProgress?>(null)
    val importProgress: StateFlow<ModelImportProgress?> = _importProgress.asStateFlow()

    /** One-shot toast message for import success/failure. */
    private val _importToast = MutableStateFlow<String?>(null)
    val importToast: StateFlow<String?> = _importToast.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    init {
        // Stay eagerly subscribed, including while the child picker temporarily covers Settings.
        viewModelScope.launch { settingsRepository.settings.collect { _settings.value = it } }
        checkForAppUpdate()
    }

    fun checkForAppUpdate() {
        viewModelScope.launch(Dispatchers.IO) {
            _availableUpdate.value = appUpdateChecker.getAvailableUpdate()
        }
    }

    fun startFlexibleUpdate(
        activity: android.app.Activity,
        launcher: androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest>
    ): Boolean {
        val info = _availableUpdate.value ?: return false
        val started = appUpdateChecker.startFlexibleUpdate(activity, info, launcher)
        if (!started) {
            _availableUpdate.value = null
        }
        return started
    }

    fun clearAvailableUpdate() { _availableUpdate.value = null }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setThemeMode(mode) }
    fun setAppTheme(theme: AppTheme) = viewModelScope.launch(Dispatchers.Default) {
        settingsRepository.setAppTheme(theme)
    }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setDynamicColor(enabled) }
    fun setFontChoice(choice: FontChoice) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setFontChoice(choice) }
    fun setFontScale(scale: Float) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setFontScale(scale) }
    fun setDefaultBackend(backend: BackendPreference) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setDefaultBackend(backend) }
    fun setWebSearchMode(mode: WebSearchMode) = viewModelScope.launch {
        settingsRepository.setWebSearchMode(mode)
    }

    fun setSearchProvider(provider: com.ai.tinymodels.domain.model.SearchProvider) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setSearchProvider(provider) }
    fun setSearchApiKey(key: String) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setSearchApiKey(key) }
    fun setSearxngUrl(url: String) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setSearxngUrl(url) }
    fun setWebReaderFallback(enabled: Boolean) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setWebReaderFallback(enabled) }
    fun setWifiOnlyDownloads(enabled: Boolean) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setWifiOnlyDownloads(enabled) }
    fun setAutoLoadLastModel(enabled: Boolean) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setAutoLoadLastModel(enabled) }
    fun setKeepScreenOn(enabled: Boolean) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setKeepScreenOn(enabled) }
    fun setShowTokenCounts(enabled: Boolean) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setShowTokenCounts(enabled) }
    fun setThinkingMode(mode: ThinkingMode) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setThinkingMode(mode) }
    fun setShowThinking(enabled: Boolean) = viewModelScope.launch(Dispatchers.Default) { settingsRepository.setShowThinking(enabled) }

    fun setDiscoverDigestEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setDiscoverDigestEnabled(enabled)
    }

    fun setReplyLanguage(tag: String) = viewModelScope.launch { settingsRepository.setReplyLanguage(tag) }

    fun setDigestTime(time: DigestTime) = viewModelScope.launch { settingsRepository.setDigestTime(time) }

    fun setChallengeReminderEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setChallengeReminderEnabled(enabled)
    }

    fun setDiscoverFollows(tagsAndTopics: String, authors: String) = viewModelScope.launch {
        settingsRepository.setDiscoverFollows(DiscoverFollows.parse(tagsAndTopics, authors))
    }

    /** Saves (or removes, when null/blank) the Hugging Face access token. */
    fun setHuggingFaceToken(token: String?) = viewModelScope.launch(Dispatchers.Default) {
        settingsRepository.setHuggingFaceToken(token)
        _clearResult.value = if (token.isNullOrBlank()) {
            context.getString(R.string.settings_token_removed)
        } else {
            context.getString(R.string.settings_token_saved)
        }
    }

    fun consumeClearResult() { _clearResult.value = null }

    fun consumeImportToast() { _importToast.value = null }

    // ---- Model Import ----
    private var importJob: Job? = null
    private val _canCancelImport = MutableStateFlow(false)
    val canCancelImport = _canCancelImport.asStateFlow()
    fun cancelImport() { if (_canCancelImport.value) importJob?.cancel() }


    /** Import a supported model file from a user-picked document URI. */
    fun importModel(sourceUri: Uri) {
        if (!_isImporting.compareAndSet(false, true)) return
        _importProgress.value = ModelImportProgress(0L, -1L)
        importJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                _importToast.value = localModelImporter(sourceUri, onImageTransfer = { _canCancelImport.value = true }) { copied, total ->
                    _importProgress.value = ModelImportProgress(copied, total)
                }
            } finally {
                _canCancelImport.value = false
                _importProgress.value = null
                _isImporting.value = false
            }
        }
    }
}
