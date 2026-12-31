package com.ai.tinymodels.core.ads

import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.AdListener
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.height
import android.content.res.ColorStateList
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.ai.tinymodels.R
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView

@Composable
internal fun AppearanceNativeAd() {
    NativeAdSlot(AdPlacement.Appearance)
}

@Composable
internal fun FontNativeAd() {
    NativeAdSlot(AdPlacement.Font)
}

/**
 * The low ad at the top of a page. Its room is kept from the start, so nothing below moves under a finger when it
 * arrives. [gap] is the space below it, which goes away together with it.
 */
@Composable
internal fun TopAd(placement: AdPlacement, eligible: Boolean = true, gap: Dp = 0.dp) =
    NativeAdSlot(placement, eligible, verticalSpacing = gap, low = true)

/** No layout node (including margins) is emitted until a native creative is available. [low] keeps room for it instead. */
@Composable
internal fun NativeAdSlot(
    placement: AdPlacement,
    eligible: Boolean = true,
    verticalSpacing: Dp = 24.dp,
    low: Boolean = false,
) {
    if (!eligible) return
    val activity = LocalContext.current.findAdActivity() ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateAsState()
    val online = rememberAdsOnline()
    val gate = rememberAllowedAdGate(online) ?: return
    val token = gate.generation.collectAsState().value

    // Privacy, connectivity, placement and host determine ownership. Pause only
    // suspends visibility and new requests; it must not dispose or reload the ad.
    val lease = remember(activity, lifecycle, placement, gate, token) {
        NativeAdLease<NativeAd>(SystemClock::elapsedRealtime) { it.destroy() }
    }
    DisposableEffect(lease) { onDispose { lease.close() } }
    val resumed = state == Lifecycle.State.RESUMED
    LaunchedEffect(lease, resumed) {
        if (!resumed) return@LaunchedEffect
        if (!AdsSdk.awaitInitialization(activity.applicationContext)) {
            lease.failed()
            return@LaunchedEffect
        }
        val active = lifecycle.currentState == Lifecycle.State.RESUMED
        if (activity.isFinishing || activity.isDestroyed ||
            !nativeRequestAllowed(eligible, online, active, gate.isCurrent(token)) ||
            !lease.resumeAndClaimRequest()
        ) return@LaunchedEffect
        try {
            AdLoader.Builder(activity, placement.unitId)
                .forNativeAd { ad ->
                    if (activity.isFinishing || activity.isDestroyed || !gate.isCurrent(token)) {
                        ad.destroy()
                    } else {
                        lease.received(ad, resumed = lifecycle.currentState == Lifecycle.State.RESUMED)
                    }
                }
                .withAdListener(object : AdListener() {
                    override fun onAdFailedToLoad(error: LoadAdError) = lease.failed()
                })
                .withNativeAdOptions(NativeAdOptions.Builder().build())
                .build()
                .loadAd(AdRequest.Builder().build())
        } catch (_: RuntimeException) {
            // An unavailable SDK must not block the host screen.
            lease.failed()
        }
    }

    key(lease) {
        val loaded by lease.creative.collectAsState()
        val ad = loaded
        if (ad != null) {
            key(ad) {
                NativeAdCard(ad, verticalSpacing, resumed && !lease.expired() && gate.isCurrent(token), low)
            }
        } else if (low && lease.awaited.collectAsState().value) {
            Card(
                Modifier.fillMaxWidth().padding(bottom = verticalSpacing).height(LOW_AD_HEIGHT * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {}
        }
    }
}

private val LOW_AD_HEIGHT = 84.dp

@Composable
private fun NativeAdCard(ad: NativeAd, verticalSpacing: Dp, visible: Boolean, low: Boolean) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = if (low) 0.dp else verticalSpacing, bottom = verticalSpacing),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth()
                .then(if (low) Modifier.height(LOW_AD_HEIGHT * LocalDensity.current.fontScale.coerceAtLeast(1f)) else Modifier),
            factory = { context ->
                val view = LayoutInflater.from(context)
                    .inflate(if (low) R.layout.native_ad_low else R.layout.native_ad_card, null, false) as NativeAdView
                view.bind(ad)
                view
            },
            update = {
                it.visibility = if (visible) View.VISIBLE else View.INVISIBLE
                it.applyColors(colors)
            },
            onRelease = { it.destroy() }
        )
    }
}

private fun NativeAdView.bind(ad: NativeAd) {
    headlineView = findViewById<TextView>(R.id.native_ad_headline).apply { text = ad.headline }
    iconView = findViewById<ImageView>(R.id.native_ad_icon).apply {
        val drawable = ad.icon?.drawable
        setImageDrawable(drawable)
        visibility = if (drawable == null) View.GONE else View.VISIBLE
    }
    bodyView = findViewById<TextView>(R.id.native_ad_body).apply {
        text = ad.body
        visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }
    callToActionView = findViewById<Button>(R.id.native_ad_action).apply {
        text = ad.callToAction
        visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }
    // The low one has no room for a picture.
    mediaView = findViewById<MediaView?>(R.id.native_ad_media)?.apply {
        mediaContent = ad.mediaContent
        visibility = if (ad.mediaContent == null) View.GONE else View.VISIBLE
    }
    setNativeAd(ad)
}

private fun NativeAdView.applyColors(colors: ColorScheme) {
    findViewById<TextView>(R.id.native_ad_label).apply {
        setBackgroundColor(colors.secondaryContainer.toArgb())
        setTextColor(colors.onSecondaryContainer.toArgb())
    }
    findViewById<TextView>(R.id.native_ad_headline).setTextColor(colors.onSurface.toArgb())
    findViewById<TextView>(R.id.native_ad_body).setTextColor(colors.onSurfaceVariant.toArgb())
    findViewById<Button>(R.id.native_ad_action).apply {
        backgroundTintList = ColorStateList.valueOf(colors.primary.toArgb())
        setTextColor(colors.onPrimary.toArgb())
    }
}
