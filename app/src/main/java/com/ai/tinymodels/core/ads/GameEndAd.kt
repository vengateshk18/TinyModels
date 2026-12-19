package com.ai.tinymodels.core.ads

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.ai.tinymodels.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.FullScreenContentCallback

/** Game state and pacing stay on-device. One app process is one session. */
internal object GameAdSession {
    private const val LAUNCHED = "launched"
    private const val LAST_SHOWN_ORDINAL = "last_shown_ordinal"
    private var firstSession: Boolean? = null
    private var installedAt = 0L
    private var completions: GameFinishCounter? = null

    fun start(context: Context) {
        if (firstSession != null) return
        val prefs = interstitialPreferences(context)
        completions = GameFinishCounter(prefs)
        firstSession = !prefs.getBoolean(LAUNCHED, false)
        installedAt = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
        }.getOrDefault(0L)
        if (firstSession == true) prefs.edit().putBoolean(LAUNCHED, true).apply()
    }

    fun recordFinished(gameId: String) {
        completions?.recordFinished(gameId)
    }

    fun ordinalFor(gameId: String?): Int = completions?.ordinalFor(gameId) ?: 0

    fun canShow(context: Context, ordinal: Int): Boolean {
        val prefs = interstitialPreferences(context)
        return InterstitialCadence.canShow(
            firstSession = firstSession != false,
            installedAt = installedAt,
            now = System.currentTimeMillis(),
            finishedOrdinal = ordinal,
            lastShownOrdinal = prefs.getInt(LAST_SHOWN_ORDINAL, 0),
            lastShownAt = prefs.getLong(LAST_INTERSTITIAL_SHOWN_AT, 0L),
        )
    }

    fun recordShown(context: Context, ordinal: Int) {
        interstitialPreferences(context).edit()
            .putInt(LAST_SHOWN_ORDINAL, ordinal)
            .putLong(LAST_INTERSTITIAL_SHOWN_AT, System.currentTimeMillis())
            .apply()
    }
}

/** Called only from result UI, never while a game is in progress. */
@Composable
internal fun rememberGameReplay(
    gameId: String?,
    busy: Boolean,
    onReplay: () -> Unit,
): () -> Unit {
    val activity = LocalContext.current.findAdActivity() ?: return onReplay
    val app = activity.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()
    val online = rememberAdsOnline()
    val replay by rememberUpdatedState(onReplay)
    val ordinal = GameAdSession.ordinalFor(gameId)

    val paced = !busy && ordinal > 0 && GameAdSession.canShow(app, ordinal)
    val canRequest = rememberAdConsent(online && paced)
    val eligibleNow by rememberUpdatedState(canRequest && online && !busy)
    var showing by remember(gameId) { mutableStateOf(false) }
    val currentResult = remember(gameId) { ResultLifetime() }
    DisposableEffect(currentResult) {
        currentResult.active = true
        onDispose { currentResult.active = false }
    }
    LaunchedEffect(canRequest, lifecycleState, activity, ordinal) {
        if (canRequest && lifecycleState == Lifecycle.State.RESUMED &&
            AdsSdk.awaitInitialization(app) && lifecycle.currentState == Lifecycle.State.RESUMED
        ) {
            replayAdCache.preload(app) { DebugAds.enabled(app) }
        }
    }
    LaunchedEffect(online, canRequest, paced) {
        if (!online || (paced && !canRequest)) replayAdCache.clear()
    }

    return playAgain@{
        if (showing) return@playAgain
        val ad = if (eligibleNow && DebugAds.enabled(app) && !activity.isDestroyed && !activity.isFinishing &&
            lifecycle.currentState == Lifecycle.State.RESUMED && GameAdSession.ordinalFor(gameId) == ordinal &&
            GameAdSession.canShow(app, ordinal)
        ) replayAdCache.take() else null
        if (ad == null) {
            replay()
            return@playAgain
        }

        showing = true
        val shownOrdinal = ordinal
        val finish: (Boolean) -> Unit = { preloadNext ->
            if (showing) {
                ad.fullScreenContentCallback = null
                showing = false
                if (currentResult.active && !activity.isDestroyed && !activity.isFinishing) {
                    if (preloadNext && eligibleNow && DebugAds.enabled(app)) {
                        replayAdCache.preload(app) { DebugAds.enabled(app) }
                    }
                    replay()
                }
            }
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() = GameAdSession.recordShown(app, shownOrdinal)
            override fun onAdDismissedFullScreenContent() = finish(true)
            override fun onAdFailedToShowFullScreenContent(error: AdError) = finish(false)
        }
        try {
            ad.show(activity)
        } catch (_: RuntimeException) {
            finish(false)
        }
    }
}

private class ResultLifetime(var active: Boolean = true)

// A cached ad was loaded with the previous choices and must not outlive them.
internal fun clearCachedReplayAd() = replayAdCache.clear()

private val replayAdCache = InterstitialAdCache(BuildConfig.AD_GAME_END)
