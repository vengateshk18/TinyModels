package com.ai.tinymodels.core.ads

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ai.tinymodels.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object DebugAds {
    private val preference = MutableStateFlow<Boolean?>(null)
    val changes = preference.asStateFlow()

    fun enabled(context: Context): Boolean =
        !BuildConfig.DEBUG || (preference.value ?: saved(context))

    fun saved(context: Context): Boolean = preferences(context).getBoolean("enabled", false)

    fun setEnabled(context: Context, showAds: Boolean) {
        if (!BuildConfig.DEBUG || showAds == enabled(context)) return
        preferences(context).edit().putBoolean("enabled", showAds).apply()
        preference.value = showAds
        if (!showAds) clearCachedReplayAd()
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences("debug_ads", Context.MODE_PRIVATE)
}

@Composable
internal fun rememberAdsEnabled(): Boolean {
    if (!BuildConfig.DEBUG) return true
    val context = LocalContext.current.applicationContext
    val saved = remember(context) { DebugAds.saved(context) }
    return DebugAds.changes.collectAsStateWithLifecycle().value ?: saved
}
