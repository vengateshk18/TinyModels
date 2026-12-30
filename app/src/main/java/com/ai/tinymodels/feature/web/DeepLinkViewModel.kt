package com.ai.tinymodels.feature.web

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.network.NetworkMonitor
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltViewModel
class DeepLinkViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    network: NetworkMonitor,
    private val settings: SettingsRepository,
) : ViewModel() {
    val online = network.isOnline

    /** Saves a linked file to the phone's Downloads folder, on Wi-Fi only when that setting is on. */
    internal fun save(file: LinkFile, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val wifiOnly = settings.settings.first().wifiOnlyDownloads
            done(runCatching {
                context.getSystemService(DownloadManager::class.java).enqueue(
                    DownloadManager.Request(Uri.parse(file.url))
                        .setTitle(file.name)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, file.name)
                        .setAllowedOverMetered(!wifiOnly)
                )
            }.isSuccess)
        }
    }
}
