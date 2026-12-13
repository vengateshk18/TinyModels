package com.ai.tinymodels.feature.startup

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import com.google.android.gms.ads.AdActivity

/** Per Activity, not per process. Never put authorization in a Bundle or SavedStateHandle. */
internal class AppEntryViewModel : ViewModel() {
    var session by mutableStateOf(AppEntrySession())
}

/** Listen across stops while another screen occupies this task. Unregister on destruction. */
internal class AppEntryInterruptions(
    private val app: Application,
    private val taskId: Int,
    private val entry: AppEntryViewModel
) : BroadcastReceiver(), Application.ActivityLifecycleCallbacks, DefaultLifecycleObserver {
    @Suppress("DEPRECATION") // Only listen for system navigation; never send CLOSE_SYSTEM_DIALOGS.
    override fun onCreate(owner: LifecycleOwner) {
        app.registerActivityLifecycleCallbacks(this)
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        }
        ContextCompat.registerReceiver(app, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        app.unregisterActivityLifecycleCallbacks(this)
        app.unregisterReceiver(this)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_SCREEN_OFF ||
            (entry.session.hasHandoff && intent.getStringExtra("reason") in setOf("homekey", "recentapps"))
        ) {
            entry.session = entry.session.backgrounded()
        }
    }

    override fun onActivityStarted(activity: Activity) {
        if (activity is AdActivity && activity.taskId == taskId) {
            entry.session = entry.session.adStarted(SystemClock.elapsedRealtime())
        }
    }

    override fun onActivityStopped(activity: Activity) {
        if (activity is AdActivity && activity.taskId == taskId &&
            !activity.isChangingConfigurations && !activity.isFinishing
        ) {
            // The ad itself left the foreground (Home, opening another app), not a dismissal.
            entry.session = entry.session.adBackgrounded()
        }
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
