package com.ai.tinymodels.feature.web

import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ai.tinymodels.R

/**
 * Whether tapped links come to this app. Only a site's owner can claim its links, so from Android 12 the person
 * has to switch this on. Null on older phones, where Android asks at the first tap.
 */
internal fun opensLinks(context: Context): Boolean? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val state = runCatching {
        context.getSystemService(DomainVerificationManager::class.java).getDomainVerificationUserState(context.packageName)
    }.getOrNull() ?: return false
    return state.isLinkHandlingAllowed && state.hostToStateMap.values.any { it != DomainVerificationUserState.DOMAIN_STATE_NONE }
}

@Composable
internal fun LinkHandlingDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val canSet = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.links_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (canSet) R.string.links_help_steps else R.string.links_help_ask))
                Text(stringResource(R.string.links_help_share))
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss(); if (canSet) openLinkSettings(context) }) {
                Text(stringResource(if (canSet) R.string.links_open_settings else R.string.common_ok))
            }
        },
        dismissButton = if (canSet) ({ TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }) else null,
    )
}

private fun openLinkSettings(context: Context) {
    val app = Uri.fromParts("package", context.packageName, null)
    // A few phones lack the direct page; the app's own page leads to the same switch.
    for (page in listOf("android.settings.APP_OPEN_BY_DEFAULT_SETTINGS", Settings.ACTION_APPLICATION_DETAILS_SETTINGS)) {
        if (runCatching { context.startActivity(Intent(page, app)) }.isSuccess) return
    }
}
