package com.ai.tinymodels.core.ads

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

internal enum class SlotStage { EMPTY, LOADING, READY, FAILED }

/**
 * One loaded ad, kept until it is shown. Buttons come and go with every turn of a game; without this each of
 * them would ask for a new ad and throw it away unseen.
 */
internal class RewardAdSlot<A : Any>(private val now: () -> Long = SystemClock::elapsedRealtime) {
    var stage by mutableStateOf(SlotStage.EMPTY)
        private set
    private var ad: A? = null
    private var loadedAt = 0L
    private var request = 0

    /** Calls [load] only when there is no fresh ad and none on its way. */
    fun fill(load: (loaded: (A) -> Unit, failed: () -> Unit) -> Unit) {
        if (stage == SlotStage.READY && now() - loadedAt > FRESH_MS) clear()
        if (stage == SlotStage.READY || stage == SlotStage.LOADING) return
        stage = SlotStage.LOADING
        val mine = ++request
        load({ loaded -> if (mine == request) { ad = loaded; loadedAt = now(); stage = SlotStage.READY } }, { if (mine == request) stage = SlotStage.FAILED })
    }

    fun take(): A? {
        if (stage == SlotStage.READY && now() - loadedAt > FRESH_MS) clear()
        return ad.also { if (it != null) clear() }
    }

    /** Also turns away an ad that is still on its way, for example after the privacy choice has changed. */
    fun clear() {
        request++
        ad = null
        stage = SlotStage.EMPTY
    }

    private companion object {
        /** Google drops a loaded ad after an hour. */
        const val FRESH_MS = 55 * 60 * 1_000L
    }
}

internal object RewardAds {
    private val slots = RewardUnit.entries.associateWith { RewardAdSlot<RewardedAd>() }
    fun slot(unit: RewardUnit): RewardAdSlot<RewardedAd> = slots.getValue(unit)
    fun clear() = slots.values.forEach { it.clear() }

    fun preload(app: Context, unit: RewardUnit) = slot(unit).fill { loaded, failed ->
        try {
            RewardedAd.load(app, unit.unitId, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) = loaded(ad)
                override fun onAdFailedToLoad(error: LoadAdError) = failed()
            })
        } catch (_: RuntimeException) {
            failed()
        }
    }

    /** False when there was nothing to show. [onReward] runs once, and only when the ad was earned. */
    fun show(activity: Activity, unit: RewardUnit, onReward: () -> Unit, onFailed: () -> Unit): Boolean {
        val ad = slot(unit).take() ?: return false
        val offer = RewardOffer<RewardedAd>(onReward).also { it.loaded(ad) }
        return showRewardedAd(activity, offer, onFailed) {}
    }
}
