package com.ai.tinymodels.core.ads

import android.content.Context
import android.os.SystemClock
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

internal const val LAST_INTERSTITIAL_SHOWN_AT = "last_shown_at"

// Keep existing game cadence across upgrades and share the impression timestamp with Server.
internal fun interstitialPreferences(context: Context) =
    context.getSharedPreferences("game_ad_cadence", Context.MODE_PRIVATE)

/** Main-thread cache. Every placement sends the SDK the same generic request. */
internal class InterstitialAdCache(private val unitId: String) {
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
        val fresh = loaded?.takeUnless { isExpired() }
        loaded = null
        return fresh
    }

    fun preload(app: Context, stillEligible: () -> Boolean = { true }) {
        if (pending || (loaded != null && !isExpired())) return
        loaded = null
        pending = true
        val token = generation
        try {
            InterstitialAd.load(
                app, unitId, AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        if (token != generation) return
                        pending = false
                        if (!stillEligible()) return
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

    private fun isExpired() = SystemClock.elapsedRealtime() - loadedAt >= 55 * 60 * 1000L
}
