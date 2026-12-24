package com.ai.tinymodels.feature.daily

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import com.ai.tinymodels.core.common.DailyChannel

/**
 * Turns a daily notification on. Android's permission question only appears here, right after the
 * user asked for the reminder, so they know what it is for.
 */
@Composable
internal fun rememberDailyOptIn(channel: DailyChannel, onEnabled: () -> Unit, onBlocked: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val enabled by rememberUpdatedState(onEnabled)
    val blocked by rememberUpdatedState(onBlocked)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && channel.canPost(context)) enabled() else blocked()
    }
    return {
        when {
            DailyChannel.missingPermission(context) -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            channel.canPost(context) -> enabled()
            else -> blocked()
        }
    }
}

/** Android's own page for this app's notifications, or for just this one when only it is off. */
internal fun openNotificationSettings(context: Context, channel: DailyChannel) {
    val appAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
    context.startActivity(
        Intent(if (appAllowed) Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS else Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .apply { if (appAllowed) putExtra(Settings.EXTRA_CHANNEL_ID, channel.id) }
    )
}
