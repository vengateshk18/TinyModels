package com.ai.tinymodels.core.ads

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.ai.tinymodels.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.FullScreenContentCallback

/** The natural breaks where a full-screen ad may follow a finished result. */
internal enum class ExitBreak(unitId: String) {
    GameResult(BuildConfig.AD_GAME_END),
    BenchmarkResult(BuildConfig.AD_BENCHMARK_EXIT),
    FinishedImage(BuildConfig.AD_IMAGE_EXIT),
    FinishedReading(BuildConfig.AD_READING_EXIT),
    SolvedPuzzle(BuildConfig.AD_DAILY_EXIT);

    val cache = InterstitialAdCache(unitId)
}

/** Pacing state stays on-device. One app process is one session. */
internal object FullScreenAdSession {
    private const val LAUNCHED = "launched"
    private const val LAST_SHOWN_ORDINAL = "last_shown_ordinal"
    private var firstSession: Boolean? = null
    private var completions: GameFinishCounter? = null
    private var lastSubject: String? = null

    fun start(context: Context) {
        if (firstSession != null) return
        val prefs = interstitialPreferences(context)
        completions = GameFinishCounter(prefs)
        firstSession = !prefs.getBoolean(LAUNCHED, false)
        if (firstSession == true) prefs.edit().putBoolean(LAUNCHED, true).apply()
    }

    fun recordFinished(gameId: String) {
        completions?.recordFinished(gameId)
    }

    /** [subject] identifies the result on screen; one result never earns two ads. */
    fun canShow(context: Context, place: ExitBreak, subject: String): Boolean {
        if (subject == lastSubject) return false
        val prefs = interstitialPreferences(context)
        val first = firstSession != false
        val now = System.currentTimeMillis()
        val lastShownAt = prefs.getLong(LAST_INTERSTITIAL_SHOWN_AT, 0L)
        return when (place) {
            ExitBreak.GameResult -> InterstitialCadence.canShowAfterGame(
                first, now, completions?.ordinalFor(subject) ?: 0, prefs.getInt(LAST_SHOWN_ORDINAL, 0), lastShownAt
            )
            else -> InterstitialCadence.canShow(first, now, lastShownAt)
        }
    }

    fun recordShown(context: Context, place: ExitBreak, subject: String) {
        lastSubject = subject
        if (place == ExitBreak.GameResult) {
            val ordinal = completions?.ordinalFor(subject) ?: 0
            if (ordinal > 0) interstitialPreferences(context).edit().putInt(LAST_SHOWN_ORDINAL, ordinal).apply()
        }
        recordFullScreenShown(context)
    }

    /** Reward ads count too, so an interstitial never follows one straight away. */
    fun recordFullScreenShown(context: Context) {
        interstitialPreferences(context).edit()
            .putLong(LAST_INTERSTITIAL_SHOWN_AT, System.currentTimeMillis())
            .apply()
    }
}

/**
 * Wraps the action that leaves a finished result. [subject] is null while there is no result to
 * leave. The action always runs first and at once; the ad, if one is due, only covers its outcome.
 */
@Composable
internal fun rememberExitAd(place: ExitBreak, subject: String?): (exit: () -> Unit) -> Unit {
    val activity = LocalContext.current.findAdActivity() ?: return { exit -> exit() }
    val app = activity.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()
    val online = rememberAdsOnline()
    val due = subject != null && FullScreenAdSession.canShow(app, place, subject)
    val canRequest = rememberAdConsent(online && due)
    val eligibleNow by rememberUpdatedState(canRequest && online)

    LaunchedEffect(place, subject, canRequest, lifecycleState, activity) {
        if (canRequest && lifecycleState == Lifecycle.State.RESUMED &&
            AdsSdk.awaitInitialization(app) && lifecycle.currentState == Lifecycle.State.RESUMED
        ) {
            place.cache.preload(app) { DebugAds.enabled(app) }
        }
    }
    LaunchedEffect(place, online, canRequest, due) {
        if (!online || (due && !canRequest)) place.cache.clear()
    }

    return leave@{ exit ->
        val ad = if (subject != null && eligibleNow && DebugAds.enabled(app) &&
            !activity.isDestroyed && !activity.isFinishing &&
            lifecycle.currentState == Lifecycle.State.RESUMED &&
            FullScreenAdSession.canShow(app, place, subject)
        ) place.cache.take() else null
        exit()
        if (ad == null || subject == null) return@leave

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() = FullScreenAdSession.recordShown(app, place, subject)
            override fun onAdDismissedFullScreenContent() {
                ad.fullScreenContentCallback = null
            }
            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                ad.fullScreenContentCallback = null
            }
        }
        try {
            ad.show(activity)
        } catch (_: RuntimeException) {
            ad.fullScreenContentCallback = null
        }
    }
}

// A cached ad was loaded with the previous choices and must not outlive them.
internal fun clearCachedExitAds() {
    ExitBreak.entries.forEach { it.cache.clear() }
    RewardAds.clear()
}
