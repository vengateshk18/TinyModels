package com.ai.tinymodels

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import com.ai.tinymodels.core.ads.GameAdSession
import com.ai.tinymodels.core.common.AppLocale
import com.ai.tinymodels.core.common.AppLocaleStore
import com.ai.tinymodels.core.common.DiscoverDigestNotifier
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.core.ui.theme.TinyModelsTheme
import com.ai.tinymodels.core.ui.theme.resolveColorScheme
import com.ai.tinymodels.data.discover.DiscoverDigestHistory
import com.ai.tinymodels.domain.model.ThemeMode
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.feature.navigation.Routes
import com.ai.tinymodels.feature.startup.AppRoot
import com.ai.tinymodels.feature.widget.WidgetNavigation
import com.ai.tinymodels.feature.widget.WidgetUpdater
import com.ai.tinymodels.feature.widget.widgetRefreshObserver
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single activity hosting the Compose navigation graph. Applies the user's
 * theme + dynamic-color preference from [SettingsRepository].
 *
 * [enableEdgeToEdge] is re-invoked whenever the theme changes so the system
 * navigation bar is painted the same solid color as the bottom
 * [androidx.compose.material3.NavigationBar] (`surfaceContainer`), and the
 * status bar stays transparent.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private companion object {
        const val DIGEST_ROUTE_STATE = "pending_digest_route"
        const val WIDGET_INTENT_STATE = "pending_widget_intent"
    }

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var networkMonitor: NetworkMonitor

    @Inject
    lateinit var digestHistory: DiscoverDigestHistory

    @Inject
    lateinit var chatRepository: ChatRepository

    private val pendingDigestRoute = MutableStateFlow<String?>(null)
    private val pendingWidgetIntent = MutableStateFlow<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.discoverDigestRoute()?.let { pendingDigestRoute.value = it }
        if (WidgetNavigation.target(intent) != null) pendingWidgetIntent.value = intent
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(DIGEST_ROUTE_STATE, pendingDigestRoute.value)
        outState.putParcelable(WIDGET_INTENT_STATE, pendingWidgetIntent.value)
    }

    private fun Intent?.discoverDigestRoute(): String? =
        DiscoverDigestNotifier.target(this)?.let { Routes.discoverDetail(it.feed.name, it.id) }

    /**
     * Applies the user's chosen app language before any resource is resolved.
     *
     * On API 33+ the platform owns per-app locales (set via [AppLocale.apply]),
     * so we must not override the configuration here or we would fight the
     * system-level per-app language setting. Below API 33 there is no such
     * API, so the stored locale is applied to the base context instead.
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        val tag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ""
        } else {
            AppLocaleStore.currentTag(newBase)
        }
        super.attachBaseContext(AppLocale.wrapContext(newBase, tag))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GameAdSession.start(applicationContext)
        lifecycle.addObserver(widgetRefreshObserver { WidgetUpdater.requestUpdate(applicationContext) })
        pendingDigestRoute.value = if (savedInstanceState == null) intent.discoverDigestRoute()
            else savedInstanceState.getString(DIGEST_ROUTE_STATE)
        pendingWidgetIntent.value = if (savedInstanceState == null) {
            intent.takeIf { WidgetNavigation.target(it) != null }
        } else {
            BundleCompat.getParcelable(savedInstanceState, WIDGET_INTENT_STATE, Intent::class.java)
        }

        // Read the persisted settings ONCE, synchronously, BEFORE the first
        // composition. Collecting the flow with a default initial value
        // instead renders the first frames with the default (light) theme
        // and then flips to the persisted (dark) theme a moment later —
        // the visible "app bar flash" on launch.
        val initialSettings = runBlocking { settingsRepository.getSettings() }

        // Apply edge-to-edge with the correct theme up front (not in a
        // LaunchedEffect after first composition) so the system bars are
        // painted the right color on the very first frame.
        val initialDarkTheme = when (initialSettings.themeMode) {
            ThemeMode.SYSTEM -> (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
        }
        val initialNavBarColor = resolveColorScheme(
            context = this,
            darkTheme = initialDarkTheme,
            dynamicColor = initialSettings.useDynamicColor,
            appTheme = initialSettings.appTheme
        ).surfaceContainer.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = android.graphics.Color.TRANSPARENT,
                darkScrim = android.graphics.Color.TRANSPARENT,
                detectDarkMode = { initialDarkTheme }
            ),
            navigationBarStyle = if (initialDarkTheme) {
                SystemBarStyle.dark(initialNavBarColor)
            } else {
                SystemBarStyle.light(initialNavBarColor, initialNavBarColor)
            }
        )

        setContent {
            val settings by settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = initialSettings)
            val digestRoute by pendingDigestRoute.collectAsStateWithLifecycle()
            val widgetIntent by pendingWidgetIntent.collectAsStateWithLifecycle()
            val unreadDigest by digestHistory.unread.collectAsStateWithLifecycle(initialValue = false)

            // Re-apply edge-to-edge whenever the theme changes, so the system
            // navigation bar follows the app theme instead of staying
            // transparent/light.
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> (resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            // Mirror the bottom NavigationBar's container color
            // (surfaceContainer) so the system navigation bar reads as a
            // continuation of it instead of a mismatched scrim.
            val navBarColor = remember(darkTheme, settings.useDynamicColor, settings.appTheme) {
                resolveColorScheme(
                    context = this@MainActivity,
                    darkTheme = darkTheme,
                    dynamicColor = settings.useDynamicColor,
                    appTheme = settings.appTheme
                ).surfaceContainer.toArgb()
            }

            LaunchedEffect(darkTheme, navBarColor) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        lightScrim = android.graphics.Color.TRANSPARENT,
                        darkScrim = android.graphics.Color.TRANSPARENT,
                        detectDarkMode = { darkTheme }
                    ),
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(navBarColor)
                    } else {
                        SystemBarStyle.light(navBarColor, navBarColor)
                    }
                )
            }

            // Ask for the notification runtime permission once (Android 13+) so the
            // model-download foreground notification is allowed to appear. Denial is
            // graceful: downloads keep working, the notification just stays hidden.
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { /* result ignored — downloads work either way */ }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            TinyModelsTheme(
                themeMode = settings.themeMode,
                appTheme = settings.appTheme,
                dynamicColor = settings.useDynamicColor,
                fontChoice = settings.fontChoice,
                fontScale = settings.fontScale
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val scope = rememberCoroutineScope()
                    AppRoot(
                        onboardingCompletedInitially = initialSettings.onboardingCompleted,
                        onOnboardingFinished = {
                            // Persist once, as soon as the tour is finished or
                            // skipped, so it never opens automatically again.
                            scope.launch {
                                settingsRepository.setOnboardingCompleted(true)
                            }
                        },
                        networkMonitor = networkMonitor,
                        digestDetailRoute = digestRoute,
                        onDigestDetailOpened = { pendingDigestRoute.compareAndSet(it, null) },
                        widgetIntent = widgetIntent,
                        onWidgetIntentOpened = { pendingWidgetIntent.compareAndSet(it, null) },
                        savedChatExists = { chatRepository.getChat(it) != null },
                        unreadDigest = unreadDigest && settings.discoverDigestEnabled,
                        markDigestRead = digestHistory::markRead
                    )
                }
            }
        }
    }
}
