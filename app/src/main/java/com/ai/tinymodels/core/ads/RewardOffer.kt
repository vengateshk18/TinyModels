package com.ai.tinymodels.core.ads

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class RewardStage { Loading, Ready, Showing, Unavailable }

/** One opt-in offer: load an ad, show it once, and grant the reward once if it is earned. */
internal class RewardOffer<A : Any>(private val grant: () -> Unit) {
    var stage by mutableStateOf(RewardStage.Loading)
        private set
    private var ad: A? = null
    private var closed = false
    private var granted = false

    fun loaded(ad: A) {
        if (closed || stage != RewardStage.Loading) return
        this.ad = ad
        stage = RewardStage.Ready
    }

    fun failed() {
        if (stage == RewardStage.Showing) return
        ad = null
        stage = RewardStage.Unavailable
    }

    fun take(): A? {
        val ready = ad?.takeIf { stage == RewardStage.Ready } ?: return null
        ad = null
        stage = RewardStage.Showing
        return ready
    }

    fun showFailed() {
        stage = RewardStage.Unavailable
    }

    /** Still honoured after [close]: the screen can be recreated while the ad covers it. */
    fun earned() {
        if (granted) return
        granted = true
        grant()
    }

    fun close() {
        closed = true
        ad = null
    }
}
