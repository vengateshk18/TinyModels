package com.ai.tinymodels.core.ads

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.delay

internal enum class RewardUnit(val unitId: String) {
    WordHint(BuildConfig.AD_GAME_HINT),
    BestMove(BuildConfig.AD_BEST_MOVE),
    ChatBackground(BuildConfig.AD_CHAT_BACKGROUND_REWARD)
}

/** A consent form may still be on screen, so an unanswered choice is not an instant failure. */
private const val CONSENT_WAIT_MS = 10_000L

/** An extra that costs one ad. Hidden while offline, because no ad could be offered. */
@Composable
internal fun RewardAdButton(unit: RewardUnit, label: String, body: String, onReward: () -> Unit) {
    if (!rememberAdsEnabled() || !rememberAdsOnline()) return
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Icon(Icons.Filled.PlayCircle, null, Modifier.size(20.dp))
        Text(label, Modifier.padding(start = 9.dp))
    }
    if (open) RewardAdDialog(unit, label, body, onReward) { open = false }
}

/**
 * States what the ad gives before anything plays, and nothing loads until it is open.
 * [onReward] can run after this screen was recreated, so it must only call a ViewModel.
 */
@Composable
internal fun RewardAdDialog(
    unit: RewardUnit,
    title: String,
    body: String,
    onReward: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activity = LocalContext.current.findAdActivity()
    val enabled = rememberAdsEnabled()
    val online = rememberAdsOnline()
    val allowed = rememberAdConsent(online)
    val offer = remember(unit) { RewardOffer<RewardedAd>(onReward) }
    val dismiss by rememberUpdatedState(onDismiss)
    DisposableEffect(offer) { onDispose { offer.close() } }
    LaunchedEffect(offer, activity, enabled, online, allowed) {
        val app = activity?.applicationContext
        if (app == null || !enabled || !online) {
            offer.failed()
            return@LaunchedEffect
        }
        if (!allowed) delay(CONSENT_WAIT_MS)
        if (!allowed || !AdsSdk.awaitInitialization(app)) offer.failed()
        else loadRewardedAd(app, unit, offer)
    }

    val watch = watch@{
        if (activity == null || activity.isFinishing || activity.isDestroyed || !DebugAds.enabled(activity)) return@watch
        val ad = offer.take() ?: return@watch
        val app = activity.applicationContext
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() = FullScreenAdSession.recordFullScreenShown(app)
            override fun onAdDismissedFullScreenContent() {
                ad.fullScreenContentCallback = null
                dismiss()
            }
            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                ad.fullScreenContentCallback = null
                offer.showFailed()
            }
        }
        try {
            ad.show(activity) { offer.earned() }
        } catch (_: RuntimeException) {
            ad.fullScreenContentCallback = null
            offer.showFailed()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.PlayCircle, null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(body)
                when (offer.stage) {
                    RewardStage.Loading -> {
                        Text(stringResource(R.string.reward_loading), style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    RewardStage.Unavailable -> Text(stringResource(R.string.reward_unavailable),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    RewardStage.Ready, RewardStage.Showing -> Unit
                }
            }
        },
        confirmButton = {
            Button(watch, enabled = offer.stage == RewardStage.Ready) { Text(stringResource(R.string.reward_watch)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

private fun loadRewardedAd(app: Context, unit: RewardUnit, offer: RewardOffer<RewardedAd>) {
    try {
        RewardedAd.load(app, unit.unitId, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) = offer.loaded(ad)
            override fun onAdFailedToLoad(error: LoadAdError) = offer.failed()
        })
    } catch (_: RuntimeException) {
        offer.failed()
    }
}
