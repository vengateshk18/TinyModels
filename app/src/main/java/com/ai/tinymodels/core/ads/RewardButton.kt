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

/**
 * An extra that costs one ad. The button itself says so, and a tap opens the ad with nothing in between.
 * The ad is loaded ahead, so it is usually there at once.
 * [onReward] can run after this screen was recreated, so it must only call a ViewModel.
 */
@Composable
internal fun RewardButton(
    unit: RewardUnit, label: String, onReward: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector = Icons.Filled.Lightbulb
) {
    val activity = LocalContext.current.findAdActivity()
    val price = rewardPrice(BuildConfig.DEBUG, rememberAdsEnabled(), rememberAdsOnline())
    val allowed = rememberAdConsent(price == RewardPrice.AD)
    val reward by rememberUpdatedState(onReward)
    val slot = RewardAds.slot(unit)
    var wanted by remember(unit) { mutableStateOf(false) }
    var missing by remember(unit) { mutableStateOf(false) }

    LaunchedEffect(price, allowed, activity, slot.stage, wanted) {
        val app = activity?.applicationContext
        if (price != RewardPrice.AD || activity == null || app == null) {
            wanted = false
            return@LaunchedEffect
        }
        if (!allowed) {
            // Starts again as soon as the privacy choice is made. Its form may still be on screen.
            slot.clear()
            if (wanted) { delay(CONSENT_WAIT_MS); wanted = false; missing = true }
            return@LaunchedEffect
        }
        when (slot.stage) {
            SlotStage.LOADING -> Unit
            SlotStage.READY -> if (wanted) {
                wanted = false
                if (!RewardAds.show(activity, unit, onReward = { reward() }, onFailed = { missing = true })) missing = true
            }
            // A failed one is only tried again when somebody wants it.
            SlotStage.EMPTY -> if (AdsSdk.awaitInitialization(app)) RewardAds.preload(app, unit) else if (wanted) { wanted = false; missing = true }
            SlotStage.FAILED -> if (wanted) { wanted = false; missing = true }
        }
    }

    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalButton(
            onClick = {
                missing = false
                if (price == RewardPrice.FREE_FOR_TESTING) onReward()
                else {
                    if (slot.stage == SlotStage.FAILED) slot.clear()
                    wanted = true
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            enabled = enabled && !wanted && price != RewardPrice.NEEDS_INTERNET,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (wanted) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(icon, null, Modifier.size(20.dp))
                Text(label, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(
                    Modifier.background(colors.tertiaryContainer, CircleShape).padding(start = 5.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (price != RewardPrice.FREE_FOR_TESTING) Icon(Icons.Filled.PlayArrow, null, Modifier.size(14.dp), tint = colors.onTertiaryContainer)
                    Text(
                        stringResource(if (price == RewardPrice.FREE_FOR_TESTING) R.string.reward_free_debug else R.string.native_ad_label),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.onTertiaryContainer
                    )
                }
            }
        }
        val note = when {
            price == RewardPrice.NEEDS_INTERNET -> R.string.reward_needs_internet
            missing -> R.string.reward_unavailable
            else -> null
        }
        if (note != null) Text(
            stringResource(note), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
        )
    }
}
