package com.ai.tinymodels.core.ads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.ai.tinymodels.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.FullScreenContentCallback

private const val SERVER_START_COUNT = "server_start_count"

/** Call the returned action only when a direct tap has already launched a server. */
@Composable
internal fun rememberServerStartAd(eligible: Boolean): () -> Unit {
    if (!eligible) return {}
    val activity = LocalContext.current.findAdActivity() ?: return {}
    val network = rememberAdsNetworkMonitor() ?: return {}
    val online by network.isOnline.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()
    val app = activity.applicationContext
    val prefs = remember(app) { interstitialPreferences(app) }
    val gate = rememberAllowedAdGate(online)
    val token = gate?.generation?.collectAsState()?.value
    val cache = remember(activity, lifecycle, gate, token) { InterstitialAdCache(BuildConfig.AD_SERVER_START) }
    DisposableEffect(cache) { onDispose { cache.clear() } }

    fun canUseAd(): Boolean = token != null && gate?.isCurrent(token) == true && network.isOnline.value &&
        !activity.isFinishing && !activity.isDestroyed && lifecycle.currentState == Lifecycle.State.RESUMED

    LaunchedEffect(cache, lifecycleState) {
        if (canUseAd() && AdsSdk.awaitInitialization(app) && canUseAd()) {
            cache.preload(app, ::canUseAd)
        }
    }

    return showAtStart@{
        if (!canUseAd()) return@showAtStart
        val due = runCatching {
            val start = InterstitialCadence.nextServerStart(prefs.getInt(SERVER_START_COUNT, 0))
            prefs.edit().putInt(SERVER_START_COUNT, start).apply()
            InterstitialCadence.canShowAtServerStart(
                start, System.currentTimeMillis(), prefs.getLong(LAST_INTERSTITIAL_SHOWN_AT, 0L)
            )
        }.getOrDefault(false)
        if (!due) return@showAtStart
        val ad = cache.take() ?: return@showAtStart

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                runCatching {
                    prefs.edit().putLong(LAST_INTERSTITIAL_SHOWN_AT, System.currentTimeMillis()).apply()
                }
            }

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
