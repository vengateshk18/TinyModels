package com.ai.tinymodels

import com.ai.tinymodels.core.ui.tiny.LocalTinyLook
import androidx.compose.runtime.CompositionLocalProvider
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import com.ai.tinymodels.domain.usecase.model.DownloadModelUseCase
import com.ai.tinymodels.feature.server.AppServerController
import com.ai.tinymodels.feature.settings.PendingLauncherIconHolder
import com.ai.tinymodels.core.ads.FullScreenAdSession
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
import com.ai.tinymodels.feature.applock.AppLockManager
import com.ai.tinymodels.feature.applock.AppUnlockScreen
import com.ai.tinymodels.feature.navigation.Routes
import com.ai.tinymodels.feature.startup.AppEntryInterruptions
import com.ai.tinymodels.feature.startup.AppEntryViewModel
import com.ai.tinymodels.feature.startup.AppRoot
import com.ai.tinymodels.feature.web.LinkEntryActivity
import com.ai.tinymodels.feature.widget.DailyChallengeWidget
import com.ai.tinymodels.feature.widget.TodayPaperWidget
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

    @Inject
    lateinit var downloadModels: DownloadModelUseCase

    @Inject
    lateinit var appLockManager: AppLockManager

    private val entry by viewModels<AppEntryViewModel>()
    private var notificationPermissionRequested = false
    private var pinSetupVisible = false
    private var lockTransitionColor = android.graphics.Color.BLACK
    private var lockTransitionCover: View? = null

    // ActivityResultRegistry funnels these contracts through this overload. Only record a
    // successful launch, and only for our result-based file, camera and photo operations.
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        super.startActivityForResult(intent, requestCode, options)
        when (intent.action) {
            Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT_TREE,
            MediaStore.ACTION_IMAGE_CAPTURE -> {
                entry.session = entry.session.pickerLaunched(requestCode, SystemClock.elapsedRealtime())
            }
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        // Cancellations use the same request code. Forward the original result to Compose.
        entry.session = entry.session.pickerReturned(requestCode)
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onResume() {
        // Android delivers the result before onResume. Never uncover an unrelated return.
        entry.session = entry.session.resumed(SystemClock.elapsedRealtime())
        super.onResume()
        if (entry.session.canShowContent(appLockManager.enabled.value)) removeLockCover()
    }

    private fun removeLockCover() {
        lockTransitionCover?.let { (it.parent as? ViewGroup)?.removeView(it) }
        lockTransitionCover = null
    }

    override fun onStop() {
        if (appLockManager.enabled.value && lockTransitionCover == null) {
            // A fast return can happen before Compose has redrawn the lock screen.
            // Cover the old frame synchronously rather than displaying protected content.
            findViewById<ViewGroup>(android.R.id.content)?.let { content ->
                val cover = View(this).apply {
                    setBackgroundColor(lockTransitionColor)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    isClickable = true
                }
                lockTransitionCover = cover
                content.addView(cover, ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ))
            }
        }
        entry.session = entry.session.stopped(isChangingConfigurations, SystemClock.elapsedRealtime())
        // Switching the launcher icon closes this activity, so it only happens once the user has left.
        if (!isChangingConfigurations) PendingLauncherIconHolder.of(this).flush()
        super.onStop()
    }

    private fun applySystemBars(darkTheme: Boolean, navBarColor: Int) {
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparent, transparent) { darkTheme },
            navigationBarStyle = if (darkTheme) SystemBarStyle.dark(navBarColor)
                else SystemBarStyle.light(navBarColor, navBarColor)
        )
    }

    private fun protectWindow(lockEnabled: Boolean) {
        val secure = lockEnabled || pinSetupVisible
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setHideOverlayWindows(secure)
        }
    }

    private fun updatePinSetupVisibility(visible: Boolean) {
        pinSetupVisible = visible
        protectWindow(appLockManager.enabled.value)
    }

    private val pendingDigestRoute = MutableStateFlow<String?>(null)
    private val pendingWidgetIntent = MutableStateFlow<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        // Deep links and notification launches are not picker/ad returns.
        if (entry.session.hasHandoff) entry.session = entry.session.backgrounded()
        super.onNewIntent(intent)
        setIntent(intent)
        intent.discoverDigestRoute()?.let { pendingDigestRoute.value = it }
        if (intent.opensPage()) {
            pendingWidgetIntent.value = intent
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(DIGEST_ROUTE_STATE, pendingDigestRoute.value)
        outState.putParcelable(WIDGET_INTENT_STATE, pendingWidgetIntent.value)
    }

    /** From a widget, the server's notification, or a link in another app. */
    private fun Intent.opensPage(): Boolean =
        WidgetNavigation.target(this) != null || action == AppServerController.OPEN_ACTION || LinkEntryActivity.page(this) != null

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
        lifecycle.addObserver(AppEntryInterruptions(application, taskId, entry))
        // Protect the very first frame, including the task preview, and keep
        // protection in sync even when credential storage completes in the background.
        protectWindow(appLockManager.enabled.value)
        lifecycleScope.launch {
            var wasEnabled = false
            appLockManager.enabled.collect { enabled ->
                if (!enabled) entry.session = entry.session.backgrounded()
                protectWindow(enabled)
                if (wasEnabled || enabled) {
                    WidgetUpdater.requestUpdate(applicationContext)
                    TodayPaperWidget.requestUpdate(applicationContext)
                }
                wasEnabled = enabled
            }
        }
        FullScreenAdSession.start(applicationContext)
        lifecycle.addObserver(widgetRefreshObserver {
            WidgetUpdater.requestUpdate(applicationContext)
            DailyChallengeWidget.requestUpdate(applicationContext)
        })
        pendingDigestRoute.value = if (savedInstanceState == null) intent.discoverDigestRoute()
            else savedInstanceState.getString(DIGEST_ROUTE_STATE)
        pendingWidgetIntent.value = if (savedInstanceState == null) {
            intent.takeIf { it.opensPage() }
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
        val initialColors = resolveColorScheme(
            context = this,
            darkTheme = initialDarkTheme,
            dynamicColor = initialSettings.useDynamicColor,
            appTheme = initialSettings.appTheme
        )
        lockTransitionColor = initialColors.surface.toArgb()
        applySystemBars(initialDarkTheme, initialColors.surfaceContainer.toArgb())

        setContent {
            val lockEnabled by appLockManager.enabled.collectAsStateWithLifecycle()
            val session = entry.session
            val canShowContent = session.canShowContent(lockEnabled)
            val protectedContent = rememberSaveableStateHolder()
            SideEffect {
                if (session.generation == entry.session.generation &&
                    (!appLockManager.enabled.value || !canShowContent)
                ) {
                    removeLockCover()
                }
            }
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
                applySystemBars(darkTheme, navBarColor)
            }

            // Ask for the notification permission (Android 13+) once a model download is running:
            // that is when its progress notification makes sense. Denial is graceful, the download
            // keeps working. Daily reminders ask for themselves when they are switched on.
            val downloading by remember { downloadModels.observeActiveDownloads().map { it.isNotEmpty() } }
                .collectAsStateWithLifecycle(initialValue = false)
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { /* result ignored — downloads work either way */ }

            LaunchedEffect(canShowContent, downloading) {
                if (canShowContent && downloading && !notificationPermissionRequested &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionRequested = true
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
                val coverColor = MaterialTheme.colorScheme.surface.toArgb()
                SideEffect { lockTransitionColor = coverColor }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (!canShowContent) {
                        key(session.generation) {
                            AppUnlockScreen(
                                manager = appLockManager,
                                onUnlocked = { entry.session = entry.session.unlocked(session.generation) }
                            )
                        }
                    } else {
                        // Withhold the entire graph while locked, including deep-link effects.
                        // Keep saveable navigation state for the next successful unlock.
                        protectedContent.SaveableStateProvider("app-content") {
                            val scope = rememberCoroutineScope()
                            CompositionLocalProvider(LocalTinyLook provides settings.tiny) {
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
                                    markDigestRead = digestHistory::markRead,
                                    appLockManager = appLockManager,
                                    onPinSetupVisible = ::updatePinSetupVisibility,
                                    chatWallpaper = settings.chatWallpaper
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
