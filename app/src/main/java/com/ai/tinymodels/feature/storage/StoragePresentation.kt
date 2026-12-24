package com.ai.tinymodels.feature.storage

import java.text.NumberFormat
import java.util.Locale

/** Distinct physical allocations. Digest interests and reading progress are counts, not extra bytes. */
internal enum class StorageArea { MODELS, IMAGE_MODELS, ADD_ONS, CHATS, DOCUMENTS, GENERATED, GAMES, DISCOVER, PARTIAL, ORPHAN, MEDIA }

/** An upgrade must keep cleanup accessible even when the generation preview is switched off. */
internal fun StorageBreakdown.visibleAreas(imagePreview: Boolean): List<StorageArea> =
    StorageArea.entries.filter { area ->
        when (area) {
            StorageArea.GENERATED -> imagePreview || hasData(StorageRemoval.All.GENERATED)
            StorageArea.IMAGE_MODELS -> imagePreview || hasData(StorageRemoval.All.IMAGE_MODELS)
            else -> true
        }
    }

internal fun StorageBreakdown.bytesFor(area: StorageArea): Long = when (area) {
    StorageArea.MODELS -> downloadedModelsBytes
    StorageArea.GENERATED -> generatedImageBytes
    StorageArea.IMAGE_MODELS -> imageModelBytes
    StorageArea.CHATS -> chatStorageBytes
    StorageArea.GAMES -> gamesBytes
    StorageArea.DOCUMENTS -> documentBytes
    StorageArea.ADD_ONS -> addOnBytes
    StorageArea.DISCOVER -> discoverCacheBytes + paperPdfBytes
    StorageArea.PARTIAL -> partialDownloadBytes
    StorageArea.ORPHAN -> orphanFileBytes
    StorageArea.MEDIA -> appCacheBytes
}

internal fun StorageBreakdown.shareFor(area: StorageArea): Float =
    if (totalTrackedBytes <= 0) 0f else (bytesFor(area).toDouble() / totalTrackedBytes).toFloat()

/** Match the model library's binary units, but measured zero really is 0 B, not an unknown remote size. */
internal fun formatMeasuredSize(bytes: Long, locale: Locale): String {
    val units = listOf("B", "KB", "MB", "GB", "TB", "PB", "EB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }
    return "${number.format(value)} ${units[index]}"
}

/** A confirmation describes exactly one operation and never stores an arbitrary filesystem callback. */
internal sealed interface StorageRemoval {
    data class Model(val file: DownloadedModelStorageItem) : StorageRemoval
    data class Partial(val file: PartialDownloadStorageItem) : StorageRemoval
    data class Orphan(val file: OrphanFileStorageItem) : StorageRemoval
    data class Chat(val chat: ChatStorageItem) : StorageRemoval
    enum class All : StorageRemoval { CHATS, IMAGES, WALLPAPERS, GENERATED, IMAGE_MODELS, GAMES, DOCUMENTS, ADD_ONS, DISCOVER, PDFS, READING, FOLLOWS, MEDIA, RESET }
}

internal val StorageUiState.Success.busy: Boolean get() = refreshing || actionInProgress != null

/** Recheck the latest snapshot when a user confirms, not just when the dialog first appeared. */
internal fun StorageUiState.Success.canConfirm(target: StorageRemoval): Boolean = !busy && with(breakdown) {
    when (target) {
        is StorageRemoval.Model -> target.file in downloadedModelItems
        is StorageRemoval.Partial -> !target.file.active && target.file in partialDownloadItems
        is StorageRemoval.Orphan -> target.file in orphanFileItems
        is StorageRemoval.Chat -> target.chat in chatItems
        is StorageRemoval.All -> hasData(target)
    }
}

internal fun StorageBreakdown.hasData(target: StorageRemoval.All): Boolean = when (target) {
    StorageRemoval.All.CHATS -> chatItems.isNotEmpty()
    StorageRemoval.All.IMAGES -> chatImageCount > 0 || chatImageBytes > 0L
    StorageRemoval.All.WALLPAPERS -> wallpaperBytes > 0L
    StorageRemoval.All.GENERATED -> generatedImageCount > 0 || generatedImageBytes > 0L
    StorageRemoval.All.IMAGE_MODELS -> imageModelBytes > 0L
    StorageRemoval.All.GAMES -> gameCount > 0
    StorageRemoval.All.DOCUMENTS -> documentCount > 0
    StorageRemoval.All.ADD_ONS -> addOnBytes > 0L
    StorageRemoval.All.DISCOVER -> discoverCacheBytes > 0
    StorageRemoval.All.PDFS -> paperPdfCount > 0 || paperPdfBytes > 0L
    StorageRemoval.All.READING -> readingPositionCount > 0
    StorageRemoval.All.FOLLOWS -> discoverFollowCount > 0 || discoverDigestEnabled
    StorageRemoval.All.MEDIA -> appCacheBytes > 0
    StorageRemoval.All.RESET -> true
}
