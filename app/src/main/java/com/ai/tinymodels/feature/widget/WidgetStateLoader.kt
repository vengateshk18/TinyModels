package com.ai.tinymodels.feature.widget

import android.content.Context
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first

object WidgetStateLoader {
    private fun entryPoint(context: Context) = EntryPointAccessors.fromApplication(
        context.applicationContext,
        WidgetEntryPoint::class.java
    )

    fun appLockEnabled(context: Context) = entryPoint(context).appLockManager().enabled

    suspend fun load(context: Context): WidgetUiState {
        val entryPoint = entryPoint(context)
        val downloadedCount = entryPoint.modelFileDao().observeDownloaded().first()
            .distinctBy { it.modelId }.size
        val lock = entryPoint.appLockManager()
        val lastChat = if (!lock.enabled.value && downloadedCount > 0) {
            entryPoint.chatDao().observeChatSummaries().first()
                .filter { it.messageCount > 0 && it.title.isNotBlank() }
                .maxByOrNull { it.updatedAt }
        } else null
        return WidgetStateResolver.resolve(
            downloadedModelCount = downloadedCount,
            lastChatTitle = lastChat?.title,
            lastChatId = lastChat?.id,
            appLockEnabled = lock.enabled.value
        )
    }
}
