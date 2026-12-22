package com.ai.tinymodels.data.imagegen

import com.ai.tinymodels.core.imagegen.ImageFileRole
import com.ai.tinymodels.core.imagegen.ImageModelFile
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.domain.model.ImageModelFamily
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImageModelPackageTest {
    @get:Rule val temp = TemporaryFolder()
    private val payload = "GGUF simulated checkpoint".encodeToByteArray()
    private val file = ImageModelFile(
        "fixture.gguf", payload.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(payload).toHexString(), ImageFileRole.CHECKPOINT,
    )
    private val manifest = ImageModelManifest(
        "fixture", 1, ImageModelFamily.SDXS, "Fixture License", listOf(file),
        512, 512, 1, 1, 1, 1f, true, 6144,
    )

    @Test fun verifiedLegacyLinkUsesNoDuplicatePayloadAndKeepsOriginalUntilDatabaseCommit() = runBlocking {
        val store = ImageModelPackageStore(temp.newFolder("studio")) { 0L }
        val original = temp.newFile("old.gguf").apply { writeBytes(payload) }
        assertTrue(store.linkVerifiedLegacy(manifest, original))
        val dest = store.directory(manifest.id).resolve(file.name)
        assertTrue(java.nio.file.Files.isSameFile(original.toPath(), dest.toPath()))
        assertTrue(original.delete())
        assertArrayEquals(payload, dest.readBytes())
    }

    @Test fun invalidLegacyCheckpointRemainsAtItsOriginalPath() = runBlocking {
        val store = ImageModelPackageStore(temp.newFolder("studio")) { 0L }
        val wrong = payload.copyOf().apply { this[3] = 3 }
        val original = temp.newFile("old.gguf").apply { writeBytes(wrong) }
        assertEquals(ImageModelTransferIssue.INVALID_FILE,
            (runCatching { store.linkVerifiedLegacy(manifest, original) }.exceptionOrNull() as ImageModelTransferException).reason)
        assertArrayEquals(wrong, original.readBytes())
        assertFalse(store.filesReady(manifest))
    }

    @Test fun invalidHashAndInvalidSizeNeverPublish() = runBlocking {
        val store = ImageModelPackageStore(temp.root, { Long.MAX_VALUE })
        for (wrong in listOf(payload.copyOf().apply { this[9] = 65 }, payload + 0, payload.copyOf(4))) {
            val failure = runCatching {
                store.importSingle(manifest, { ByteArrayInputStream(wrong) })
            }.exceptionOrNull() as ImageModelTransferException
            assertEquals(ImageModelTransferIssue.INVALID_FILE, failure.reason)
            assertFalse(store.filesReady(manifest))
            assertEquals(0L, store.bytesUsed())
        }
    }

    @Test fun correctHashIsPublishedUnderCanonicalNameAndCanBeDeleted() = runBlocking {
        val store = ImageModelPackageStore(temp.root, { Long.MAX_VALUE })
        val progress = mutableListOf<Long>()
        store.importSingle(manifest, { ByteArrayInputStream(payload) }) { progress += it }
        assertArrayEquals(payload, store.directory(manifest.id).resolve(file.name).readBytes())
        assertTrue(store.filesReady(manifest))
        assertEquals(payload.size.toLong(), progress.last())
        assertEquals(payload.size.toLong(), store.bytesUsed())
        store.delete(manifest)
        assertFalse(store.filesReady(manifest))
        assertEquals(0L, store.bytesUsed())
    }

    @Test fun anInvalidReimportDoesNotReplaceWorkingWeights() = runBlocking {
        val store = ImageModelPackageStore(temp.root, { Long.MAX_VALUE })
        store.importSingle(manifest, { ByteArrayInputStream(payload) })
        val corrupted = payload.copyOf().apply { this[lastIndex] = 0 }
        val error = runCatching {
            store.importSingle(manifest, { ByteArrayInputStream(corrupted) })
        }.exceptionOrNull() as ImageModelTransferException
        assertEquals(ImageModelTransferIssue.INVALID_FILE, error.reason)
        assertArrayEquals(payload, store.directory(manifest.id).resolve(file.name).readBytes())
        assertEquals(payload.size.toLong(), store.bytesUsed())
    }

    @Test fun exportReadsTheVerifiedCanonicalFileUnderTheOperationGate() = runBlocking {
        val store = ImageModelPackageStore(temp.root, { Long.MAX_VALUE })
        store.importSingle(manifest, { ByteArrayInputStream(payload) })
        val copy = store.exclusive {
            store.exportSingle(manifest) { exported, source ->
                assertEquals(file.name, exported.name)
                assertEquals(file.sizeBytes, exported.sizeBytes)
                val error = runCatching { store.exclusive { store.delete(manifest) } }.exceptionOrNull()
                assertEquals(ImageModelTransferIssue.BUSY, (error as ImageModelTransferException).reason)
                source.readBytes()
            }
        }
        assertArrayEquals(payload, copy)
        assertTrue(store.filesReady(manifest))
    }

    @Test fun tamperedExportDoesNotOpenTheDestinationEvenWhenSizeMatches() = runBlocking {
        val store = ImageModelPackageStore(temp.root, { Long.MAX_VALUE })
        store.importSingle(manifest, { ByteArrayInputStream(payload) })
        store.directory(manifest.id).resolve(file.name).writeBytes(payload.copyOf().apply { this[0] = 0 })
        var started = false
        val error = runCatching {
            store.exclusive { store.exportSingle(manifest) { _, _ -> started = true } }
        }.exceptionOrNull() as ImageModelTransferException
        assertEquals(ImageModelTransferIssue.INVALID_FILE, error.reason)
        assertFalse(started)
    }

    @Test fun insufficientFreeSpaceDoesNotOpenInput() = runBlocking {
        val store = ImageModelPackageStore(temp.root, { 50L })
        val failure = runCatching {
            store.importSingle(manifest, { error("Input must not open") })
        }.exceptionOrNull() as ImageModelTransferException
        assertEquals(ImageModelTransferIssue.LOW_STORAGE, failure.reason)
        assertFalse(store.filesReady(manifest))
    }

    @Test fun operationGateRejectsDeleteWhileGenerationHoldsLease() = runBlocking {
        val store = ImageModelPackageStore(temp.root, { Long.MAX_VALUE })
        val ready = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val output = async {
            store.exclusive {
                ready.complete(Unit)
                release.await()
            }
        }
        ready.await()
        try {
            val failure = runCatching { store.exclusive {} }.exceptionOrNull() as ImageModelTransferException
            assertEquals(ImageModelTransferIssue.BUSY, failure.reason)
        } finally {
            release.complete(Unit)
            output.await()
        }
        store.exclusive { assertFalse(store.filesReady(manifest)) }
    }

    @Test fun pauseKeepsBytesButDiscardDoesNotRemoveInstalledModel() = runBlocking {
        val store = ImageModelPackageStore(temp.root, { Long.MAX_VALUE })
        store.importSingle(manifest, { ByteArrayInputStream(payload) })
        store.downloadDirectory(manifest).resolve(file.name).writeBytes(payload.copyOf(8))
        assertEquals(8L, store.partialDownloadBytes(manifest))
        store.discardDownload(manifest)
        assertEquals(0L, store.partialDownloadBytes(manifest))
        assertTrue(store.filesReady(manifest))
    }

    @Test fun downloadPresentationDistinguishesRetainedPrefixFromDiscardedTransfer() {
        val cancelled = DownloadWorkSnapshot(DownloadWorkStage.CANCELLED)
        val paused = presentImageDownload(cancelled, 8, 16, 512, false)
        val discarded = presentImageDownload(cancelled, 0, 16, 512, false)
        assertEquals(ImageModelDownloadPhase.PAUSED, paused.phase)
        assertEquals(8L, paused.downloadedBytes)
        assertEquals(520L, paused.requiredFreeBytes)
        assertEquals(ImageModelDownloadPhase.IDLE, discarded.phase)
        assertEquals(528L, discarded.requiredFreeBytes)
        val verification = presentImageDownload(
            DownloadWorkSnapshot(DownloadWorkStage.RUNNING, verifying = true), 16, 16, 512, false,
        )
        assertEquals(ImageModelDownloadPhase.VERIFYING, verification.phase)
        assertEquals(ImageModelDownloadPhase.COMPLETE, presentImageDownload(cancelled, 0, 16, 512, true).phase)
    }

    @Test fun speedMeasuresOnlyByteGrowthAfterResumeAndRangeRestart() {
        val rate = ImageModelTransferRate()
        rate.observe(120_000L, 100L)
        assertEquals(0L, rate.bytesPerSecond(100L))
        rate.observe(130_000L, 1_100L)
        assertEquals(10_000L, rate.bytesPerSecond(1_100L))
        rate.observe(1_000L, 1_200L) // HTTP ignored Range; do not use the old prefix as a baseline.
        assertEquals(0L, rate.bytesPerSecond(1_200L))
        rate.observe(5_000L, 2_200L)
        assertEquals(4_000L, rate.bytesPerSecond(2_200L))
        assertEquals(0L, rate.bytesPerSecond(3_200L))
    }

    @Test fun onlyTheActiveTransferShowsSpeed() {
        val running = DownloadWorkSnapshot(DownloadWorkStage.RUNNING, bytesPerSecond = 1_500)
        assertEquals(1_500L, presentImageDownload(running, 8, 16, 512, false).bytesPerSecond)
        assertEquals(0L, presentImageDownload(running.copy(verifying = true), 16, 16, 512, false).bytesPerSecond)
        assertEquals(0L, presentImageDownload(running, 16, 16, 512, true).bytesPerSecond)
        val inactive = DownloadWorkStage.entries.filter { it != DownloadWorkStage.RUNNING }
        for (stage in inactive) {
            assertEquals(0L, presentImageDownload(running.copy(stage = stage), 8, 16, 512, false).bytesPerSecond)
        }
    }

    @Test fun matchingPartialContentRangeIsRequiredAndIgnoredRangeRestarts() {
        assertEquals(8L, downloadWriteOffset(8, 16, 206, "bytes 8-15/16", 8))
        assertEquals(0L, downloadWriteOffset(8, 16, 200, null, 16))
        assertNull(downloadWriteOffset(8, 16, 206, "bytes 9-15/16", 7))
        assertNull(downloadWriteOffset(0, 16, 206, "bytes 0-15/16", 16))
        assertNull(downloadWriteOffset(8, 16, 206, "bytes 8-15/*", 8))
        assertNull(downloadWriteOffset(8, 16, 206, "bytes 8-14/16", 7))
        assertNull(downloadWriteOffset(8, 16, 206, "bytes 8-15/16", 9))
    }
}
