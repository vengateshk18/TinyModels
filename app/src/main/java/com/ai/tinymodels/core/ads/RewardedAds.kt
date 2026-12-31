package com.ai.tinymodels.core.ads

import android.app.Activity
import com.ai.tinymodels.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.rewarded.RewardedAd

internal enum class RewardUnit(val unitId: String) {
    WordHint(BuildConfig.AD_GAME_HINT),
    BestMove(BuildConfig.AD_BEST_MOVE),
    ChatBackground(BuildConfig.AD_CHAT_BACKGROUND_REWARD),
    TinyLook(BuildConfig.AD_TINY_REWARD)
}

/** A consent form may still be on screen, so an unanswered choice is not an instant failure. */
internal const val CONSENT_WAIT_MS = 10_000L

/** Shows a loaded ad. [onClosed] runs once it is gone, earned or not. False when there was none to show. */
internal fun showRewardedAd(activity: Activity, offer: RewardOffer<RewardedAd>, onFailed: () -> Unit = {}, onClosed: () -> Unit): Boolean {
    if (activity.isFinishing || activity.isDestroyed || !DebugAds.enabled(activity)) return false
    val ad = offer.take() ?: return false
    val app = activity.applicationContext
    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
        override fun onAdShowedFullScreenContent() = FullScreenAdSession.recordFullScreenShown(app)
        override fun onAdDismissedFullScreenContent() {
            ad.fullScreenContentCallback = null
            onClosed()
        }
        override fun onAdFailedToShowFullScreenContent(error: AdError) {
            ad.fullScreenContentCallback = null
            offer.showFailed()
            onFailed()
        }
    }
    return try {
        ad.show(activity) { offer.earned() }
        true
    } catch (_: RuntimeException) {
        ad.fullScreenContentCallback = null
        offer.showFailed()
        false
    }
}
