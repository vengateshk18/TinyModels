package com.ai.tinymodels.core.ads

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.ai.tinymodels.BuildConfig
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

@Composable
internal fun ChatBanner(eligible: Boolean) {
    val activity = LocalContext.current.findAdActivity() ?: return
    if (!rememberAdConsent(eligible)) return

    var ready by remember(activity) { mutableStateOf(false) }
    LaunchedEffect(activity) {
        ready = AdsSdk.awaitInitialization(activity.applicationContext)
    }
    if (!ready) return

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthDp = maxWidth.value.toInt()
        if (widthDp >= 120) AdaptiveChatBanner(activity, widthDp)
    }
}

@Composable
private fun AdaptiveChatBanner(activity: Activity, widthDp: Int) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateAsState()
    var loaded by remember(activity, lifecycle, widthDp) { mutableStateOf<AdView?>(null) }

    DisposableEffect(activity, lifecycle, widthDp) {
        val banner = AdView(activity).apply {
            adUnitId = BuildConfig.AD_CHAT_BANNER
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, widthDp))
        }
        var disposed = false
        var requested = false
        banner.adListener = object : AdListener() {
            override fun onAdLoaded() {
                if (!disposed) loaded = banner
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    banner.resume()
                    if (!requested && !activity.isFinishing && !activity.isDestroyed && DebugAds.enabled(activity)) {
                        requested = true
                        runCatching { banner.loadAd(AdRequest.Builder().build()) }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> banner.pause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            disposed = true
            lifecycle.removeObserver(observer)
            banner.destroy()
        }
    }

    if (state == Lifecycle.State.RESUMED) {
        loaded?.let { view ->
            Box(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 24.dp), contentAlignment = Alignment.Center) {
                AndroidView(factory = { view })
            }
        }
    }
}
