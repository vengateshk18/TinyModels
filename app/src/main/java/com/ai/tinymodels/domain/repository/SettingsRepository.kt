package com.ai.tinymodels.domain.repository

import com.ai.tinymodels.domain.daily.DailyReminders
import com.ai.tinymodels.domain.daily.DigestTime
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.WebSearchMode
import com.ai.tinymodels.domain.model.AppTheme
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.ChatWallpaper
import com.ai.tinymodels.domain.model.DiscoverFollows
import com.ai.tinymodels.domain.model.FontChoice
import com.ai.tinymodels.domain.model.SearchProvider
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.voice.VoicePreferences
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>
    /** What is really saved, never a default shown while loading: background work depends on it. */
    val dailyReminders: Flow<DailyReminders>

    /**
     * One-shot blocking read of the persisted settings. Used at app start
     * (before first composition) so the theme is correct on the very first
     * frame — collecting [settings] with a default initial value instead
     * causes a visible theme flash (light -> dark) on launch.
     */
    suspend fun getSettings(): AppSettings

    suspend fun setThemeMode(mode: ThemeMode)
    /** Stores a palette and its color source in one update. A manual choice turns wallpaper colors off. */
    suspend fun setAppTheme(theme: AppTheme, useDynamicColor: Boolean = false)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setChatWallpaper(wallpaper: ChatWallpaper)
    /** Unlocks every special background for a day and applies [wallpaper]; the free choice returns afterwards. */
    suspend fun unlockSpecialWallpaper(wallpaper: ChatWallpaper)
    suspend fun unlockTiny()
    suspend fun setFontChoice(choice: FontChoice)
    suspend fun setFontScale(scale: Float)
    /** How long App Server may run, in minutes; null until it is stopped. */
    suspend fun setServerLimit(minutes: Int?)
    suspend fun setDefaultBackend(backend: BackendPreference)

    /** Global availability gate for the model's web_search tool. */
    suspend fun setWebSearchMode(mode: WebSearchMode)
    suspend fun setWebSearchEnabled(enabled: Boolean)

    suspend fun setSearchProvider(provider: SearchProvider)
    suspend fun setSearchApiKey(key: String)
    suspend fun setSearxngUrl(url: String)
    suspend fun setWebReaderFallback(enabled: Boolean)
    /** Global "always search" — searches before every reply. */
    suspend fun setWebSearchAlways(enabled: Boolean)

    /** When true, model downloads wait for an unmetered connection (Wi-Fi). */
    suspend fun setWifiOnlyDownloads(enabled: Boolean)

    /** Auto-load the last-used model on chat entry. */
    suspend fun setAutoLoadLastModel(enabled: Boolean)

    /** Keep the screen on while generating. */
    suspend fun setKeepScreenOn(enabled: Boolean)

    /** Show per-message token counts in chat footers. */
    suspend fun setShowTokenCounts(enabled: Boolean)

    /** Whether the model should show reasoning or answer directly. */
    suspend fun setThinkingMode(mode: com.ai.tinymodels.domain.model.ThinkingMode)

    /** Whether the UI should display the model's reasoning when it exists. */
    suspend fun setShowThinking(enabled: Boolean)

    /**
     * Marks the first-run intro as completed (or skipped). Once true the tour
     * never opens automatically again; it stays available from Settings.
     */
    suspend fun setOnboardingCompleted(completed: Boolean)

    suspend fun setDiscoverDigestEnabled(enabled: Boolean)
    /** A language tag from [com.ai.tinymodels.domain.voice.ReplyLanguage], or empty for the question's own language. */
    suspend fun setReplyLanguage(tag: String)
    suspend fun setVoicePreferences(voice: VoicePreferences)
    suspend fun setTiny(look: com.ai.tinymodels.domain.model.TinyLook)
    suspend fun setDigestTime(time: DigestTime)
    suspend fun setChallengeReminderEnabled(enabled: Boolean)
    suspend fun setDiscoverFollows(follows: DiscoverFollows)

    /** Returns the modelId of the last successfully loaded model, or null. */
    suspend fun getLastUsedModelId(): String?

    fun observeLastUsedModelId(): Flow<String?>

    /** Persists [modelId] as the last-used model. */
    suspend fun setLastUsedModelId(modelId: String)

    /** The stored Hugging Face access token (trimmed), or null when unset. */
    val huggingFaceToken: Flow<String?>

    /** One-shot read of the stored Hugging Face token. */
    suspend fun getHuggingFaceToken(): String?

    /** Persists (or clears, when null/blank) the Hugging Face access token. */
    suspend fun setHuggingFaceToken(token: String?)
}
