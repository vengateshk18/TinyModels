package com.ai.tinymodels.core.ads

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.core.network.NetworkMonitor
import com.google.android.gms.ads.MobileAds
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AdsNetworkEntryPoint {
    fun networkMonitor(): NetworkMonitor
}

@Composable
internal fun rememberAdsOnline(): Boolean =
    rememberAdsNetworkMonitor()?.isOnline?.collectAsStateWithLifecycle()?.value ?: false

@Composable
internal fun rememberAdsNetworkMonitor(): NetworkMonitor? {
    if (LocalInspectionMode.current) return null
    val context = LocalContext.current.applicationContext
    return remember(context) {
        EntryPointAccessors.fromApplication(context, AdsNetworkEntryPoint::class.java).networkMonitor()
    }
}

internal object AdsSdk {
    private val initializing = AtomicBoolean()
    private val initialized = CompletableDeferred<Boolean>()

    suspend fun awaitInitialization(context: Context): Boolean {
        val requested = withContext(Dispatchers.IO) {
            if (!DebugAds.enabled(context)) return@withContext false
            if (initializing.compareAndSet(false, true)) {
                try {
                    MobileAds.initialize(context) { initialized.complete(true) }
                } catch (_: RuntimeException) {
                    initialized.complete(false)
                }
            }
            true
        }
        return requested && DebugAds.enabled(context) && initialized.await() && DebugAds.enabled(context)
    }
}
