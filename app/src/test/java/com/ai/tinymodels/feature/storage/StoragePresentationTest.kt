package com.ai.tinymodels.feature.storage

import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoragePresentationTest {
    private val screen = File("src/main/java/com/ai/tinymodels/feature/storage/StorageScreen.kt").readText()

    @Test fun measuredStorageDoesNotUseTheUnspecifiedModelSizeFallback() {
        assertFalse("0 bytes are measured, not unknown", "Formatters.formatBytes" in screen)
        assertFalse("Show a meaningful empty state", "common_unknown" in screen)
        assertEquals("0 B", formatMeasuredSize(0L, Locale.US))
        assertEquals("1.5 KB", formatMeasuredSize(1536, Locale.US))
        assertEquals("1,5 KB", formatMeasuredSize(1536, Locale.GERMANY))
    }

    @Test fun individualCleanupActionsPreserveTheOtherCategories() {
        for (action in listOf(
            "clearGames", "clearDiscoverCache", "clearDiscoverFollows", "clearReadingPositions",
            "clearPaperPdfs", "clearChatImages", "clearChats", "clearAppCache",
            "clearDocuments", "clearAddOns", "clearGeneratedImages", "clearImageModels", "clearChatWallpapers"
        )) assertTrue("Storage should expose $action", "viewModel.$action()" in screen)
    }

    @Test fun aRefreshMustDisableDestructiveActionsAndKeepTheLastMeasurementVisible() {
        val snapshot = StorageUiState.Success(StorageBreakdown(gameCount = 1))
        assertTrue(snapshot.canConfirm(StorageRemoval.All.GAMES))
        assertFalse(snapshot.copy(refreshing = true).canConfirm(StorageRemoval.All.GAMES))
        assertFalse(snapshot.copy(actionInProgress = "Busy").canConfirm(StorageRemoval.All.GAMES))
        assertFalse(snapshot.copy(breakdown = StorageBreakdown()).canConfirm(StorageRemoval.All.GAMES))
    }

    @Test fun separateDatabaseAndCacheAllocationsAreNotCountedTwice() {
        val data = StorageBreakdown(
            downloadedModelsBytes = 320, partialDownloadBytes = 16, orphanFileBytes = 32,
            databaseBytes = 8, databaseWalBytes = 1, chatImageBytes = 5, gamesBytes = 29,
            discoverCacheBytes = 25, paperPdfBytes = 50, appCacheBytes = 2, documentBytes = 7, addOnBytes = 11
        )
        assertEquals(14L, data.bytesFor(StorageArea.CHATS))
        assertEquals(75L, data.bytesFor(StorageArea.DISCOVER))
        assertEquals(data.totalTrackedBytes, StorageArea.entries.sumOf { data.bytesFor(it) })
        assertEquals(1f, StorageArea.entries.sumOf { data.shareFor(it).toDouble() }.toFloat(), .0001f)
        assertTrue(StorageArea.entries.all { StorageBreakdown().shareFor(it) == 0f })
    }

    @Test fun dismissStaleConfirmationsAndProtectActiveDownloadRows() {
        val model = PartialDownloadStorageItem("id", "file", "model", "id", 50L, "file.part")
        val pending = StorageRemoval.Partial(model)
        val data = StorageBreakdown(partialDownloadItems = listOf(model))
        assertTrue(StorageUiState.Success(data).canConfirm(pending))
        val active = model.copy(active = true)
        val working = StorageUiState.Success(data.copy(partialDownloadItems = listOf(active)))
        assertFalse(working.canConfirm(pending))
        assertFalse(working.canConfirm(StorageRemoval.Partial(active)))
        assertFalse(StorageUiState.Success(StorageBreakdown()).canConfirm(pending))
    }

    @Test fun aDigestMayStillBeEnabledWithoutInterestsAndTheDatabaseMayBeEmptyButAllocated() {
        val data = StorageUiState.Success(StorageBreakdown(
            discoverDigestEnabled = true, gamesBytes = 2048L, databaseBytes = 4096L
        ))
        assertTrue(data.canConfirm(StorageRemoval.All.FOLLOWS))
        assertFalse(data.canConfirm(StorageRemoval.All.GAMES))
        assertFalse(data.canConfirm(StorageRemoval.All.CHATS))
        assertFalse(data.canConfirm(StorageRemoval.All.IMAGES))
        assertFalse(data.canConfirm(StorageRemoval.All.READING))
    }

    @Test fun generatedImagesCountOnceAndClearWithoutDeletingModelsOrChatCopies() {
        val data = StorageBreakdown(
            generatedImageBytes = 750, generatedImageCount = 2, imageModelBytes = 1100,
            chatImageBytes = 200, wallpaperBytes = 180
        )
        assertEquals(750L, data.bytesFor(StorageArea.GENERATED))
        assertEquals(1100L, data.bytesFor(StorageArea.IMAGE_MODELS))
        assertEquals(380L, data.bytesFor(StorageArea.CHATS))
        assertEquals(2230L, data.totalTrackedBytes)
        assertEquals(data.totalTrackedBytes, StorageArea.entries.sumOf { data.bytesFor(it) })
        assertTrue(data.hasData(StorageRemoval.All.GENERATED))
        assertTrue(data.hasData(StorageRemoval.All.IMAGE_MODELS))
        assertFalse(StorageBreakdown().hasData(StorageRemoval.All.GENERATED))
        assertFalse(StorageBreakdown().hasData(StorageRemoval.All.IMAGE_MODELS))
    }

    @Test fun disabledPreviewHidesEmptyRowsButNeverHidesUserData() {
        val empty = StorageBreakdown()
        assertFalse(StorageArea.GENERATED in empty.visibleAreas(false))
        assertFalse(StorageArea.IMAGE_MODELS in empty.visibleAreas(false))
        assertTrue(StorageArea.GENERATED in empty.visibleAreas(true))
        assertTrue(StorageArea.IMAGE_MODELS in empty.visibleAreas(true))
        val installed = empty.copy(imageModelBytes = 20)
        assertTrue(StorageArea.IMAGE_MODELS in installed.visibleAreas(false))
        assertFalse(StorageArea.GENERATED in installed.visibleAreas(false))
        assertTrue(StorageArea.GENERATED in empty.copy(generatedImageCount = 1).visibleAreas(false))
    }
}
