package com.ai.tinymodels.core.ads

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

/** Game state and pacing stay on-device. One app process is one session. */
internal object GameAdSession {
    private const val PREFS = "game_ad_cadence"
    private const val LAUNCHED = "launched"
    private const val FINISHED = "finished"
    private const val LAST_SHOWN_AT = "last_shown_at"
    private const val LAST_SHOWN_ORDINAL = "last_shown_ordinal"
    private var firstSession: Boolean? = null
    private var installedAt = 0L

    fun start(context: Context) {
        if (firstSession != null) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        firstSession = !prefs.getBoolean(LAUNCHED, false)
        installedAt = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
        }.getOrDefault(0L)
        if (firstSession == true) prefs.edit().putBoolean(LAUNCHED, true).apply()
    }

    fun recordFinished(context: Context, gameId: String): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "game:" + gameId
        val existing = prefs.getInt(key, 0)
        if (existing > 0) return existing
        val ordinal = prefs.getInt(FINISHED, 0) + 1
        prefs.edit().putInt(FINISHED, ordinal).putInt(key, ordinal).apply()
        return ordinal
    }

    fun canShow(context: Context, ordinal: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return InterstitialCadence.canShow(
            firstSession = firstSession != false,
            installedAt = installedAt,
            now = System.currentTimeMillis(),
            finishedOrdinal = ordinal,
            lastShownOrdinal = prefs.getInt(LAST_SHOWN_ORDINAL, 0),
            lastShownAt = prefs.getLong(LAST_SHOWN_AT, 0L),
        )
    }

    fun recordShown(context: Context, ordinal: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(LAST_SHOWN_ORDINAL, ordinal)
            .putLong(LAST_SHOWN_AT, System.currentTimeMillis())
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
    var ordinal by remember(gameId) { mutableIntStateOf(0) }
    LaunchedEffect(gameId) {
        if (gameId != null) ordinal = GameAdSession.recordFinished(app, gameId)
    }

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
            ReplayAdCache.preload(app)
        }
    }
    LaunchedEffect(online, canRequest, paced) {
        if (!online || (paced && !canRequest)) ReplayAdCache.clear()
    }

    return playAgain@{
        if (showing) return@playAgain
        val ad = if (eligibleNow && !activity.isDestroyed && !activity.isFinishing &&
            lifecycle.currentState == Lifecycle.State.RESUMED && GameAdSession.canShow(app, ordinal)
        ) ReplayAdCache.take() else null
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
                    if (preloadNext && eligibleNow) ReplayAdCache.preload(app)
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
internal fun clearCachedReplayAd() = ReplayAdCache.clear()

/** Accessed exclusively on the main thread; the SDK never receives game or player data. */
private object ReplayAdCache {
    private const val MAX_AGE_MS = 55 * 60 * 1000L
    private var loaded: InterstitialAd? = null
    private var loadedAt = 0L
    private var pending = false
    private var generation = 0L

    fun clear() {
        generation++
        pending = false
        loaded = null
    }

    fun take(): InterstitialAd? {
        val fresh = loaded?.takeIf { SystemClock.elapsedRealtime() - loadedAt < MAX_AGE_MS }
        loaded = null
        return fresh
    }

    fun preload(app: Context) {
        if (pending || (loaded != null && SystemClock.elapsedRealtime() - loadedAt < MAX_AGE_MS)) return
        loaded = null
        pending = true
        val token = generation
        try {
            InterstitialAd.load(
                app, BuildConfig.AD_GAME_END, AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        if (token != generation) return
                        pending = false
                        loaded = ad
                        loadedAt = SystemClock.elapsedRealtime()
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        if (token == generation) pending = false
                    }
                }
            )
        } catch (_: RuntimeException) {
            pending = false
        }
    }
}
