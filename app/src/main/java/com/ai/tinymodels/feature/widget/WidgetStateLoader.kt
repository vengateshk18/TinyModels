package com.ai.tinymodels.feature.widget

import android.content.Context
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first

object WidgetStateLoader {
    suspend fun load(context: Context): WidgetUiState {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetEntryPoint::class.java
        )
        val downloadedCount = entryPoint.modelFileDao().observeDownloaded().first()
            .distinctBy { it.modelId }.size
        val lastChat = if (downloadedCount > 0) {
            entryPoint.chatDao().observeChatSummaries().first()
                .filter { it.messageCount > 0 && it.title.isNotBlank() }
                .maxByOrNull { it.updatedAt }
        } else null
        return WidgetStateResolver.resolve(
            downloadedModelCount = downloadedCount,
            lastChatTitle = lastChat?.title,
            lastChatId = lastChat?.id
        )
    }
}
