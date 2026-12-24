package com.ai.tinymodels.feature.storage

data class DownloadedModelStorageItem(
    val modelId: String,
    val fileName: String,
    val displayName: String,
    val sizeBytes: Long,
    val path: String
)

data class PartialDownloadStorageItem(
    val modelId: String?,
    val fileName: String?,
    val displayName: String,
    val detail: String,
    val sizeBytes: Long,
    val path: String,
    val active: Boolean = false
)

data class OrphanFileStorageItem(
    val displayName: String,
    val detail: String,
    val sizeBytes: Long,
    val path: String
)

data class ChatStorageItem(
    val chatId: String,
    val title: String,
    val messageCount: Int
)

data class StorageBreakdown(
    val downloadedModelsBytes: Long = 0L,
    val downloadedModelItems: List<DownloadedModelStorageItem> = emptyList(),
    val partialDownloadBytes: Long = 0L,
    val partialDownloadItems: List<PartialDownloadStorageItem> = emptyList(),
    val orphanFileBytes: Long = 0L,
    val orphanFileItems: List<OrphanFileStorageItem> = emptyList(),
    val databaseBytes: Long = 0L,
    val databaseWalBytes: Long = 0L,
    val chatImageBytes: Long = 0L,
    val chatImageCount: Int = 0,
    val chatItems: List<ChatStorageItem> = emptyList(),
    val messageCount: Int = 0,
    val totalTokensGenerated: Long = 0L,
    val pausedDownloadCount: Int = 0,
    val gamesBytes: Long = 0L,
    val documentBytes: Long = 0L,
    val documentCount: Int = 0,
    val addOnBytes: Long = 0L,
    val gameCount: Int = 0,
    val discoverCacheBytes: Long = 0L,
    val discoverFollowCount: Int = 0,
    val discoverDigestEnabled: Boolean = false,
    val appCacheBytes: Long = 0L,
    val readingPositionCount: Int = 0,
    val paperPdfBytes: Long = 0L,
    val paperPdfCount: Int = 0,
    val generatedImageBytes: Long = 0L,
    val generatedImageCount: Int = 0,
    val imageModelBytes: Long = 0L,
    val wallpaperBytes: Long = 0L
) {
    val chatCount: Int get() = chatItems.size
    val chatStorageBytes: Long get() = databaseBytes + databaseWalBytes + chatImageBytes + wallpaperBytes
    val totalTrackedBytes: Long get() = downloadedModelsBytes + partialDownloadBytes + orphanFileBytes + chatStorageBytes +
        documentBytes + addOnBytes +
        gamesBytes + discoverCacheBytes + paperPdfBytes + appCacheBytes + generatedImageBytes + imageModelBytes
}

sealed interface StorageUiState {
    data object Loading : StorageUiState
    data class Success(
        val breakdown: StorageBreakdown,
        val actionInProgress: String? = null,
        val message: String? = null,
        val refreshing: Boolean = false
    ) : StorageUiState
    data class Error(val message: String) : StorageUiState
}
