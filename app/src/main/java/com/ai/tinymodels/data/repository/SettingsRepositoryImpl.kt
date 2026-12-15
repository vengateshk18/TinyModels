package com.ai.tinymodels.data.repository

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.WebSearchMode
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.DiscoverFollows
import com.ai.tinymodels.domain.model.FontChoice
import com.ai.tinymodels.domain.model.SearchProvider
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.model.ThinkingMode
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "tiny_models_settings")

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : SettingsRepository {

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val THEME_MODE = stringPreferencesKey(TinyConstants.PREFS_THEME_MODE)
        val APP_THEME = stringPreferencesKey(TinyConstants.PREFS_APP_THEME)
        val DYNAMIC_COLOR = booleanPreferencesKey(TinyConstants.PREFS_DYNAMIC_COLOR)
        val FONT_CHOICE = stringPreferencesKey(TinyConstants.PREFS_FONT_CHOICE)
        val FONT_SCALE = floatPreferencesKey(TinyConstants.PREFS_FONT_SCALE)
        val DEFAULT_BACKEND = stringPreferencesKey(TinyConstants.PREFS_DEFAULT_BACKEND)
        val WEB_SEARCH_ENABLED = booleanPreferencesKey(TinyConstants.PREFS_WEB_SEARCH_ENABLED)
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey(TinyConstants.PREFS_WIFI_ONLY_DOWNLOADS)
        val AUTO_LOAD_LAST_MODEL = booleanPreferencesKey(TinyConstants.PREFS_AUTO_LOAD_LAST_MODEL)
        val KEEP_SCREEN_ON = booleanPreferencesKey(TinyConstants.PREFS_KEEP_SCREEN_ON)
        val SHOW_TOKEN_COUNTS = booleanPreferencesKey(TinyConstants.PREFS_SHOW_TOKEN_COUNTS)
        val THINKING_MODE = stringPreferencesKey(TinyConstants.PREFS_THINKING_MODE)
        val SHOW_THINKING = booleanPreferencesKey(TinyConstants.PREFS_SHOW_THINKING)
        val ONBOARDING_COMPLETED = booleanPreferencesKey(TinyConstants.PREFS_ONBOARDING_COMPLETED)
        val LAST_USED_MODEL_ID = stringPreferencesKey(TinyConstants.PREFS_LAST_USED_MODEL_ID)
        val HUGGINGFACE_TOKEN = stringPreferencesKey(TinyConstants.PREFS_HUGGING_FACE_TOKEN)
        val SEARCH_PROVIDER = stringPreferencesKey(TinyConstants.PREFS_SEARCH_PROVIDER)
        val SEARCH_API_KEY = stringPreferencesKey(TinyConstants.PREFS_SEARCH_API_KEY)
        val SEARXNG_URL = stringPreferencesKey(TinyConstants.PREFS_SEARXNG_URL)
        val WEB_READER_FALLBACK = booleanPreferencesKey(TinyConstants.PREFS_WEB_READER_FALLBACK)
        val WEB_SEARCH_ALWAYS = booleanPreferencesKey(TinyConstants.PREFS_WEB_SEARCH_ALWAYS)
        val DISCOVER_DIGEST_ENABLED = booleanPreferencesKey("discover_digest_enabled")
        val DISCOVER_TAGS_TOPICS = stringSetPreferencesKey("discover_tags_topics")
        val DISCOVER_AUTHORS = stringSetPreferencesKey("discover_authors")
    }

    private fun Preferences.toAppSettings() = AppSettings(
        themeMode = this[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.DARK,
        appTheme = this[Keys.APP_THEME]?.let { runCatching { AppTheme.valueOf(it) }.getOrNull() }
            ?: AppTheme.DEFAULT,
        useDynamicColor = this[Keys.DYNAMIC_COLOR] ?: true,
        fontChoice = this[Keys.FONT_CHOICE]?.let { runCatching { FontChoice.valueOf(it) }.getOrNull() }
            ?: FontChoice.SYSTEM,
        fontScale = this[Keys.FONT_SCALE] ?: 1.0f,
        defaultBackend = this[Keys.DEFAULT_BACKEND]?.let { runCatching { BackendPreference.valueOf(it) }.getOrNull() }
            ?: BackendPreference.AUTO,
        webSearchEnabled = this[Keys.WEB_SEARCH_ENABLED] ?: true,
        searchProvider = this[Keys.SEARCH_PROVIDER]
            ?.let { runCatching { SearchProvider.valueOf(it) }.getOrNull() }
            ?: SearchProvider.KEYLESS,
        searchApiKey = this[Keys.SEARCH_API_KEY] ?: "",
        searxngUrl = this[Keys.SEARXNG_URL] ?: "",
        webReaderFallback = this[Keys.WEB_READER_FALLBACK] ?: false,
        webSearchAlways = this[Keys.WEB_SEARCH_ALWAYS] ?: false,
        wifiOnlyDownloads = this[Keys.WIFI_ONLY_DOWNLOADS] ?: false,
        autoLoadLastModel = this[Keys.AUTO_LOAD_LAST_MODEL] ?: true,
        keepScreenOn = this[Keys.KEEP_SCREEN_ON] ?: true,
        showTokenCounts = this[Keys.SHOW_TOKEN_COUNTS] ?: false,
        thinkingMode = this[Keys.THINKING_MODE]
            ?.let { runCatching { ThinkingMode.valueOf(it) }.getOrNull() }
            ?: ThinkingMode.ANSWER_ONLY,
        showThinking = this[Keys.SHOW_THINKING] ?: true,
        onboardingCompleted = this[Keys.ONBOARDING_COMPLETED] ?: false,
        discoverDigestEnabled = this[Keys.DISCOVER_DIGEST_ENABLED] ?: false,
        discoverFollows = DiscoverFollows(
            tagsAndTopics = this[Keys.DISCOVER_TAGS_TOPICS].orEmpty(),
            authors = this[Keys.DISCOVER_AUTHORS].orEmpty()
        )
    )

    // Hot, eagerly-shared state so collectors (and Settings) see the latest
    // persisted values immediately instead of a default-then-real flip.
    override val settings: StateFlow<AppSettings> = context.dataStore.data
        .map { prefs -> prefs.toAppSettings() }
        .stateIn(repositoryScope, SharingStarted.Eagerly, AppSettings())

    override suspend fun getSettings(): AppSettings =
        context.dataStore.data.first().toAppSettings()

    // WorkManager must see the persisted opt-in on process startup.
    override val discoverDigestEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.DISCOVER_DIGEST_ENABLED] ?: false }

    override suspend fun setDiscoverDigestEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DISCOVER_DIGEST_ENABLED] = enabled }
    }

    override suspend fun setDiscoverFollows(follows: DiscoverFollows) {
        context.dataStore.edit {
            it[Keys.DISCOVER_TAGS_TOPICS] = follows.tagsAndTopics
            it[Keys.DISCOVER_AUTHORS] = follows.authors
        }
    }

    /** This store contains only ordinary app preferences, never App Lock or ad consent. */
    internal suspend fun resetPreferences() {
        context.dataStore.edit { prefs ->
            prefs.clear()
            // Keep web access opt-in after a user-initiated reset.
            prefs[Keys.WEB_SEARCH_ENABLED] = false
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    override suspend fun setAppTheme(theme: AppTheme, useDynamicColor: Boolean) {
        context.dataStore.edit {
            it[Keys.APP_THEME] = theme.name
            it[Keys.DYNAMIC_COLOR] = useDynamicColor
        }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setFontChoice(choice: FontChoice) {
        context.dataStore.edit { it[Keys.FONT_CHOICE] = choice.name }
    }

    override suspend fun setFontScale(scale: Float) {
        context.dataStore.edit { it[Keys.FONT_SCALE] = scale }
    }

    override suspend fun setDefaultBackend(backend: BackendPreference) {
        context.dataStore.edit { it[Keys.DEFAULT_BACKEND] = backend.name }
    }

    override suspend fun setWebSearchMode(mode: WebSearchMode) {
        context.dataStore.edit {
            it[Keys.WEB_SEARCH_ENABLED] = mode.enabled
            it[Keys.WEB_SEARCH_ALWAYS] = mode.always
        }
    }

    override suspend fun setWebSearchEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WEB_SEARCH_ENABLED] = enabled }
    }

    override suspend fun setSearchProvider(provider: SearchProvider) {
        context.dataStore.edit { it[Keys.SEARCH_PROVIDER] = provider.name }
    }

    override suspend fun setSearchApiKey(key: String) {
        context.dataStore.edit { it[Keys.SEARCH_API_KEY] = key.trim() }
    }

    override suspend fun setSearxngUrl(url: String) {
        context.dataStore.edit { it[Keys.SEARXNG_URL] = url.trim() }
    }

    override suspend fun setWebReaderFallback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WEB_READER_FALLBACK] = enabled }
    }

    override suspend fun setWebSearchAlways(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WEB_SEARCH_ALWAYS] = enabled }
    }

    override suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WIFI_ONLY_DOWNLOADS] = enabled }
    }

    override suspend fun setAutoLoadLastModel(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_LOAD_LAST_MODEL] = enabled }
    }

    override suspend fun setKeepScreenOn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    override suspend fun setShowTokenCounts(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_TOKEN_COUNTS] = enabled }
    }

    override suspend fun setThinkingMode(mode: ThinkingMode) {
        context.dataStore.edit { it[Keys.THINKING_MODE] = mode.name }
    }

    override suspend fun setShowThinking(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_THINKING] = enabled }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    override suspend fun getLastUsedModelId(): String? =
        observeLastUsedModelId().first()

    override fun observeLastUsedModelId(): Flow<String?> =
        context.dataStore.data.map { it[Keys.LAST_USED_MODEL_ID] }

    override suspend fun setLastUsedModelId(modelId: String) {
        context.dataStore.edit { it[Keys.LAST_USED_MODEL_ID] = modelId }
    }

    override val huggingFaceToken: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.HUGGINGFACE_TOKEN]?.trim()?.takeIf { it.isNotBlank() }
    }

    override suspend fun getHuggingFaceToken(): String? = huggingFaceToken.first()

    override suspend fun setHuggingFaceToken(token: String?) {
        val trimmed = token?.trim()?.takeIf { it.isNotBlank() }
        context.dataStore.edit { prefs ->
            if (trimmed == null) prefs.remove(Keys.HUGGINGFACE_TOKEN)
            else prefs[Keys.HUGGINGFACE_TOKEN] = trimmed
        }
    }
}
