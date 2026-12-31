package com.ai.tinymodels.domain.model

import androidx.annotation.StringRes
import com.ai.tinymodels.R
import com.ai.tinymodels.domain.daily.DigestTime
import com.ai.tinymodels.domain.voice.VoicePreferences

/** Visual theme preference. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Color theme / palette preference. */
enum class AppTheme {
    DEFAULT,
    GITHUB,
    VERCEL,
    NIGHT_OWL,
    DRACULA,
    NORD,
    CATPPUCCIN
}

/**
 * Font family choices for the app UI. SYSTEM uses the device default;
 * the rest are downloaded on-demand via Google Fonts (requires network
 * on first use, then cached by GMS).
 */
enum class FontChoice(@StringRes val labelRes: Int, val googleFontName: String?) {
    SYSTEM(R.string.font_system, null),
    ABEL(R.string.font_abel, "Abel"),
    INTER(R.string.font_inter, "Inter"),
    ROBOTO(R.string.font_roboto, "Roboto"),
    PACIFICO(R.string.font_pacifico, "Pacifico"),
    ABRIL_FATFACE(R.string.font_abril_fatface, "Abril Fatface")
}

/**
 * User-tunable app-level settings. Persisted via DataStore.
 * Inference settings (temperature, topK, topP, maxContextTokens,
 * systemInstruction) are now per-session (stored in Room on each Chat).
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val appTheme: AppTheme = AppTheme.DEFAULT,
    val useDynamicColor: Boolean = true,
    val chatWallpaper: ChatWallpaper = ChatWallpaper.PLAIN,
    /** When the special backgrounds lock again, or 0 while they are locked. */
    val specialWallpapersUntil: Long = 0L,
    /** When Tiny's colours and movements cost an ad again; 0 while they do. */
    val tinyLookUntil: Long = 0L,
    val fontChoice: FontChoice = FontChoice.SYSTEM,
    val fontScale: Float = 1.0f,
    /** How long App Server may run, in minutes; null until it is stopped. */
    val serverLimitMinutes: Int? = null,
    val defaultBackend: BackendPreference = BackendPreference.AUTO,
    /**
     * Global availability gate for the model's web_search tool. Each chat
     * can then opt in/out individually (per-chat column in Room).
     */
    val webSearchEnabled: Boolean = true,
    /** Where web results come from; keyless is the zero-config default. */
    val searchProvider: SearchProvider = SearchProvider.KEYLESS,
    /** API key for Brave/Tavily. Stored like the Hugging Face token. */
    val searchApiKey: String = "",
    /** Base URL of the user's own SearXNG instance. */
    val searxngUrl: String = "",
    /** Send unreadable pages to r.jina.ai (shares the URL; opt-in). */
    val webReaderFallback: Boolean = false,
    /** When true, search the web before every reply (uses extra context). */
    val webSearchAlways: Boolean = false,
    /**
     * When true, model downloads require an unmetered connection (Wi-Fi).
     * A 4 GB model on mobile data is how users burn a month's quota in an hour.
     */
    val wifiOnlyDownloads: Boolean = false,
    /** Auto-load the last-used model when entering chat (else pick manually). */
    val autoLoadLastModel: Boolean = true,
    /** Keep the screen on while the model is generating (else allow sleep). */
    val keepScreenOn: Boolean = true,
    /** Include per-message token estimates in Chat insights. */
    val showTokenCounts: Boolean = false,
    /** Whether the model should show reasoning or answer directly. */
    val thinkingMode: ThinkingMode = ThinkingMode.ANSWER_ONLY,
    /** Whether the UI should display the model's reasoning when it exists. */
    val showThinking: Boolean = true,
    /**
     * Whether the first-run intro has been completed or skipped. Persisted so
     * the tour plays once per install and is then only available on demand
     * from Settings — never again automatically.
     */
    val onboardingCompleted: Boolean = false,
    /** Language of every reply in chats and Voice Mode; empty answers in the language of the question. */
    val replyLanguage: String = "",
    val voice: VoicePreferences = VoicePreferences(),
    val tiny: TinyLook = TinyLook(),
    val discoverDigestEnabled: Boolean = false,
    val digestTime: DigestTime = DigestTime.MORNING,
    /** Evening reminder while today's game challenge is unsolved. */
    val challengeReminderEnabled: Boolean = false,
    val discoverFollows: DiscoverFollows = DiscoverFollows()
)
