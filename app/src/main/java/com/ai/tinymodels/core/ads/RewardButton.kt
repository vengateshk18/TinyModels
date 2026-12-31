package com.ai.tinymodels.core.ads

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.BuildConfig
import com.ai.tinymodels.R
import kotlinx.coroutines.delay

/** What an extra costs right now. */
internal enum class RewardPrice { AD, NEEDS_INTERNET, FREE_FOR_TESTING }

/** Extras are free only in debug builds, and there only until test ads are switched on in the settings. */
internal fun rewardPrice(debugBuild: Boolean, adsEnabled: Boolean, online: Boolean): RewardPrice = when {
    debugBuild && !adsEnabled -> RewardPrice.FREE_FOR_TESTING
    online -> RewardPrice.AD
    else -> RewardPrice.NEEDS_INTERNET
}

/** One extra that is paid with an ad. [start] opens the ad at once; its reward runs only when the ad was watched. */
internal class RewardAction(val price: RewardPrice, val waiting: Boolean, val missing: Boolean, val start: (reward: () -> Unit) -> Unit)

/**
 * The ad is loaded ahead, so it is usually there at once. The reward can run after this screen was recreated, so it
 * must only call a ViewModel.
 */
@Composable
internal fun rememberRewardAction(unit: RewardUnit): RewardAction {
    val activity = LocalContext.current.findAdActivity()
    val price = rewardPrice(BuildConfig.DEBUG, rememberAdsEnabled(), rememberAdsOnline())
    val allowed = rememberAdConsent(price == RewardPrice.AD)
    val slot = RewardAds.slot(unit)
    var wanted by remember(unit) { mutableStateOf<(() -> Unit)?>(null) }
    var missing by remember(unit) { mutableStateOf(false) }

    LaunchedEffect(price, allowed, activity, slot.stage, wanted) {
        val app = activity?.applicationContext
        if (price != RewardPrice.AD || activity == null || app == null) {
            wanted = null
            return@LaunchedEffect
        }
        fun none() { wanted = null; missing = true }
        if (!allowed) {
            // Starts again as soon as the privacy choice is made. Its form may still be on screen.
            slot.clear()
            if (wanted != null) { delay(CONSENT_WAIT_MS); none() }
            return@LaunchedEffect
        }
        when (slot.stage) {
            SlotStage.LOADING -> Unit
            SlotStage.READY -> wanted?.let { reward ->
                wanted = null
                if (!RewardAds.show(activity, unit, onReward = reward, onFailed = { missing = true })) missing = true
            }
            // A failed one is only tried again when somebody wants it.
            SlotStage.EMPTY -> if (AdsSdk.awaitInitialization(app)) RewardAds.preload(app, unit) else if (wanted != null) none()
            SlotStage.FAILED -> if (wanted != null) none()
        }
    }
    return RewardAction(price, wanted != null, missing) { reward ->
        missing = false
        when (price) {
            RewardPrice.FREE_FOR_TESTING -> reward()
            RewardPrice.NEEDS_INTERNET -> Unit
            RewardPrice.AD -> if (wanted == null) {
                if (slot.stage == SlotStage.FAILED) slot.clear()
                wanted = reward
            }
        }
    }
}

/** Names the price on the thing itself, so an ad never comes as a surprise. */
@Composable
internal fun RewardTag(price: RewardPrice, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.background(colors.tertiaryContainer, CircleShape).padding(start = 5.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (price != RewardPrice.FREE_FOR_TESTING) Icon(Icons.Filled.PlayArrow, null, Modifier.size(14.dp), tint = colors.onTertiaryContainer)
        Text(
            stringResource(if (price == RewardPrice.FREE_FOR_TESTING) R.string.reward_free_debug else R.string.native_ad_label),
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.onTertiaryContainer
        )
    }
}

/** Says why there is no ad to watch, when there is none. */
@Composable
internal fun RewardNote(action: RewardAction) {
    val note = when {
        action.price == RewardPrice.NEEDS_INTERNET -> R.string.reward_needs_internet
        action.missing -> R.string.reward_unavailable
        else -> return
    }
    Text(
        stringResource(note), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** An extra that costs one ad. The button itself says so, and a tap opens the ad with nothing in between. */
@Composable
internal fun RewardButton(
    unit: RewardUnit, label: String, onReward: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector = Icons.Filled.Lightbulb
) {
    val action = rememberRewardAction(unit)
    val reward by rememberUpdatedState(onReward)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalButton(
            onClick = { action.start { reward() } },
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            enabled = enabled && !action.waiting && action.price != RewardPrice.NEEDS_INTERNET,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (action.waiting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(icon, null, Modifier.size(20.dp))
                Text(label, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                RewardTag(action.price)
            }
        }
        RewardNote(action)
    }
}
