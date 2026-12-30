package com.ai.tinymodels.feature.models.downloaded

import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.addons.AddOnWait
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.data.imagegen.ImageModelTransferIssue
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadedLibraryTest {
    private fun file(id: String, name: String, size: Long = 100, imported: Boolean = false, format: ModelFormat = ModelFormat.GGUF) =
        DownloadedModelFile(id, name, FileDownloadStatus.DOWNLOADED, size, "/models/$id", null, imported, format)

    private fun text(name: String, size: Long = 100, added: Long = 0, used: Long? = null, speed: Float? = null) =
        TextModel(file("maker/$name", "$name.gguf", size), name, "maker", addedAt = added, use = ModelUse(used, if (used == null) 0 else 1, speed))

    private fun picture(id: String = ImageModelCatalog.SDXS_ID, name: String = "SDXS") =
        PictureModel(ImageModel(checkNotNull(ImageModelCatalog.find(id)), 5), name, "concedo")

    private val ready = Essential.entries.map { EssentialModel(it, AddOnState.Ready) }
    private val none = Essential.entries.map { EssentialModel(it, AddOnState.Missing) }

    // ---- names ----

    @Test fun namesReadLikeWordsWithoutFileDetails() {
        assertEquals("Qwen3 1.7B", friendlyModelName(file("Qwen/Qwen3-1.7B-GGUF", "Qwen3-1.7B-Q4_K_M.gguf")))
        assertEquals("gemma 3 1b it", friendlyModelName(file("ggml-org/gemma-3-1b-it-GGUF", "gemma-3-1b-it-Q4_K_M.gguf")))
        assertEquals("Llama 3.2 3B Instruct", friendlyModelName(file("Llama-3.2-3B-Instruct-Q4/K/M", "Llama-3.2-3B-Instruct-Q4_K_M.gguf", imported = true)))
        assertEquals("a name is never empty", "Q4_K_M", friendlyModelName(file("x/Q4_K_M", "Q4_K_M.gguf", imported = true)))
    }

    // ---- photo readers ----

    @Test fun aPhotoReaderJoinsItsModelInsteadOfBeingARowOfItsOwn() {
        val model = file("hf/SmolVLM2-GGUF", "SmolVLM2-Q8_0.gguf", 437)
        val reader = file("hf/SmolVLM2-GGUF", "mmproj-SmolVLM2-Q8_0.gguf", 109)
        val rows = joinPhotoReaders(listOf(model, reader))
        assertEquals(listOf(model to 109L), rows)
    }

    @Test fun aPhotoReaderWithoutItsModelStaysVisibleSoItCanBeDeleted() {
        val reader = file("hf/SmolVLM2-GGUF", "mmproj-SmolVLM2-Q8_0.gguf", 109)
        assertEquals(listOf(reader to 0L), joinPhotoReaders(listOf(reader)))
    }

    @Test fun oneReaderIsCountedOnceEvenForTwoVersionsOfAModel() {
        val a = file("hf/V", "V-Q4_K_M.gguf", 10)
        val b = file("hf/V", "V-Q8_0.gguf", 20)
        val reader = file("hf/V", "mmproj-V.gguf", 5)
        assertEquals(listOf(a to 5L, b to 0L), joinPhotoReaders(listOf(a, b, reader)))
    }

    @Test fun onlyAGgufModelMadeForPhotosCanMissItsReader() {
        assertEquals(PhotoReader.MISSING, photoReader(canSee = false, "image-text-to-text", ModelFormat.GGUF))
        assertEquals(PhotoReader.READY, photoReader(canSee = true, "image-text-to-text", ModelFormat.GGUF))
        assertEquals(PhotoReader.NONE, photoReader(canSee = false, "text-generation", ModelFormat.GGUF))
        assertEquals(PhotoReader.NONE, photoReader(canSee = false, "image-text-to-text", ModelFormat.LITERTLM))
        assertEquals(PhotoReader.NONE, photoReader(canSee = false, null, ModelFormat.GGUF))
    }

    // ---- sorting ----

    private val a = text("alpha", size = 30, added = 1, used = 50, speed = 4f)
    private val b = text("Beta", size = 10, added = 3, used = null)
    private val c = text("gamma", size = 20, added = 2, used = 90, speed = 9f)

    @Test fun everySortPutsTheRightModelFirst() {
        fun names(sort: LibrarySort) = listOf(a, b, c).sortedFor(sort).map { it.name }
        assertEquals(listOf("gamma", "alpha", "Beta"), names(LibrarySort.RECENT))
        assertEquals(listOf("Beta", "gamma", "alpha"), names(LibrarySort.NEWEST))
        assertEquals("upper and lower case count the same", listOf("alpha", "Beta", "gamma"), names(LibrarySort.NAME))
        assertEquals(listOf("alpha", "gamma", "Beta"), names(LibrarySort.LARGEST))
        assertEquals(listOf("Beta", "gamma", "alpha"), names(LibrarySort.SMALLEST))
        assertEquals("not measured comes last", listOf("gamma", "alpha", "Beta"), names(LibrarySort.FASTEST))
    }

    @Test fun modelsThatWereNeverUsedAreSortedByDownloadDate() {
        val old = text("old", added = 1); val new = text("new", added = 9)
        assertEquals(listOf(new, old), listOf(old, new).sortedFor(LibrarySort.RECENT))
        assertEquals(listOf(new, old), listOf(old, new).sortedFor(LibrarySort.FASTEST))
    }

    // ---- filters, search and states ----

    private val full = DownloadedLibrary(
        texts = listOf(a, b, c), pictures = listOf(picture()), essentials = ready, transfers = emptyList(), freeBytes = 1_000
    )

    @Test fun countsHoldOnlyWhatIsReadyToUse() {
        assertEquals(8, full.count(LibraryFilter.ALL))
        assertEquals(3, full.count(LibraryFilter.TEXT))
        assertEquals(1, full.count(LibraryFilter.IMAGE))
        assertEquals(4, full.count(LibraryFilter.ESSENTIAL))
        assertEquals(4, full.copy(essentials = none).count(LibraryFilter.ALL))
    }

    @Test fun aFilterShowsOnlyItsOwnGroup() {
        val view = full.view(LibraryFilter.IMAGE, LibrarySort.RECENT, "")
        assertTrue(view.texts.isEmpty() && view.essentials.isEmpty())
        assertEquals(1, view.pictures.size)
        assertEquals(LibraryState.LIST, view.state)
    }

    @Test fun missingEssentialsAreOfferedOnlyInTheirOwnGroup() {
        val library = full.copy(essentials = none)
        assertTrue(library.view(LibraryFilter.ALL, LibrarySort.RECENT, "").essentials.isEmpty())
        assertEquals(4, library.view(LibraryFilter.ESSENTIAL, LibrarySort.RECENT, "").essentials.size)
    }

    @Test fun searchLooksAtNamesMakersAndFileNames() {
        fun found(query: String) = full.view(LibraryFilter.ALL, LibrarySort.NAME, query)
        assertEquals(listOf("Beta"), found(" beta ").texts.map { it.name })
        assertEquals(3, found("MAKER").texts.size)
        assertEquals(1, found("tinySDdistilled").pictures.size)
        assertEquals(LibraryState.NO_MATCH, found("mistral").state)
    }

    @Test fun everyKindOfEmptyIsToldApart() {
        val empty = DownloadedLibrary(emptyList(), emptyList(), none, emptyList(), 1)
        assertEquals(LibraryState.EMPTY, empty.view(LibraryFilter.ALL, LibrarySort.RECENT, "").state)
        assertEquals(LibraryState.EMPTY_GROUP, full.copy(pictures = emptyList()).view(LibraryFilter.IMAGE, LibrarySort.RECENT, "").state)
        assertEquals(LibraryState.LIST, empty.view(LibraryFilter.ESSENTIAL, LibrarySort.RECENT, "").state)
        val loading = empty.copy(transfers = listOf(ActiveDownload(modelId = "m/n", fileName = "n.gguf", status = DownloadStatus.DOWNLOADING).asTransfer()))
        assertEquals("a running download is something to show", LibraryState.LIST, loading.view(LibraryFilter.ALL, LibrarySort.RECENT, "").state)
        assertEquals(LibraryState.EMPTY_GROUP, loading.view(LibraryFilter.IMAGE, LibrarySort.RECENT, "").state)
    }

    @Test fun storageAddsUpPerGroupAndWarnsWhenLittleIsLeft() {
        val storage = full.copy(transfers = listOf(ActiveDownload(modelId = "m/n", fileName = "n.gguf", status = DownloadStatus.PAUSED,
            downloadedBytes = 7, totalBytes = 10).asTransfer())).storage
        assertEquals(60L, storage.text)
        assertEquals(682_847_200L, storage.image)
        assertEquals(Essential.entries.sumOf { it.bytes }, storage.essential)
        assertEquals(7L, storage.unfinished)
        assertEquals(storage.text + storage.image + storage.essential + 7, storage.used)
        assertTrue(LibraryStorage(1, 0, 0, 0, free = 1_900_000_000).almostFull)
        assertFalse(LibraryStorage(1, 0, 0, 0, free = 2_100_000_000).almostFull)
        assertFalse("nothing to free yet", LibraryStorage(0, 0, 0, 0, free = 5).almostFull)
    }

    // ---- downloads ----

    @Test fun textDownloadsKeepTheirReason() {
        fun phase(status: DownloadStatus, error: String? = null) =
            ActiveDownload(modelId = "maker/Phi-4-GGUF", fileName = "Phi-4-Q4_K_M.gguf", status = status, error = error).asTransfer()
        assertEquals(TransferPhase.PREPARING, phase(DownloadStatus.CHECKING_SIZE).phase)
        assertEquals(TransferPhase.WAITING to TransferReason.INTERNET, phase(DownloadStatus.WAITING_FOR_NETWORK).run { phase to reason })
        assertEquals(TransferPhase.RUNNING, phase(DownloadStatus.DOWNLOADING).phase)
        assertEquals(TransferPhase.PAUSED, phase(DownloadStatus.PAUSED).phase)
        assertEquals("No space", phase(DownloadStatus.FAILED, "No space").error)
        assertEquals("Phi 4", phase(DownloadStatus.DOWNLOADING).name)
        assertEquals(LibraryKind.TEXT, phase(DownloadStatus.DOWNLOADING).kind)
    }

    @Test fun pictureDownloadsKeepTheirReason() {
        val manifest = ImageModelCatalog.entries.first()
        fun transfer(phase: ImageModelDownloadPhase, issue: ImageModelTransferIssue? = null) =
            ImageModelDownloadStatus(phase, 5, 10, 0, issue, 3).asTransfer(manifest, "SDXS", null)
        assertNull(transfer(ImageModelDownloadPhase.IDLE))
        assertNull(transfer(ImageModelDownloadPhase.COMPLETE))
        assertEquals(TransferPhase.WAITING to TransferReason.TURN, transfer(ImageModelDownloadPhase.QUEUED)?.run { phase to reason })
        assertEquals(TransferPhase.CHECKING, transfer(ImageModelDownloadPhase.VERIFYING)?.phase)
        assertEquals(TransferReason.SPACE, transfer(ImageModelDownloadPhase.FAILED, ImageModelTransferIssue.LOW_STORAGE)?.reason)
        assertEquals(TransferReason.DAMAGED, transfer(ImageModelDownloadPhase.FAILED, ImageModelTransferIssue.INVALID_FILE)?.reason)
        assertEquals(TransferReason.CONNECTION, transfer(ImageModelDownloadPhase.FAILED, ImageModelTransferIssue.IO)?.reason)
        assertEquals(50, transfer(ImageModelDownloadPhase.DOWNLOADING)?.percent)
    }

    @Test fun essentialDownloadsKeepTheirReason() {
        fun transfer(state: AddOnState) = EssentialModel(Essential.VOICES, state).asTransfer()
        assertNull(transfer(AddOnState.Ready))
        assertNull(transfer(AddOnState.Missing))
        assertEquals(TransferReason.WIFI, transfer(AddOnState.Downloading(null, waiting = AddOnWait.WIFI))?.reason)
        assertEquals(TransferReason.INTERNET, transfer(AddOnState.Downloading(null, waiting = AddOnWait.CONNECTION))?.reason)
        assertEquals(TransferReason.TURN, transfer(AddOnState.Downloading(null, waiting = AddOnWait.QUEUED))?.reason)
        assertEquals(TransferPhase.RUNNING, transfer(AddOnState.Downloading(.2f, 2, 10))?.phase)
        assertEquals(TransferReason.SPACE, transfer(AddOnState.Failed(noSpace = true))?.reason)
        assertEquals(TransferReason.CONNECTION, transfer(AddOnState.Failed(noSpace = false))?.reason)
    }

    @Test fun transfersBelongToTheirFilter() {
        val library = full.copy(transfers = listOfNotNull(EssentialModel(Essential.CHESS, AddOnState.Paused(1, 2)).asTransfer()))
        assertEquals(1, library.view(LibraryFilter.ALL, LibrarySort.RECENT, "").transfers.size)
        assertEquals(1, library.view(LibraryFilter.ESSENTIAL, LibrarySort.RECENT, "").transfers.size)
        assertEquals(0, library.view(LibraryFilter.TEXT, LibrarySort.RECENT, "").transfers.size)
        assertEquals("a search is about finished models", 0, library.view(LibraryFilter.ALL, LibrarySort.RECENT, "alpha").transfers.size)
    }

    // ---- layout ----

    @Test fun theLayoutFollowsTheSpace() {
        assertEquals(LibraryLayout.LIST, libraryLayout(412f, 800f))
        assertEquals("a phone held sideways", LibraryLayout.SIDE, libraryLayout(835f, 300f))
        assertEquals("a tablet upright", LibraryLayout.GRID, libraryLayout(720f, 1100f))
        assertEquals("a tablet sideways", LibraryLayout.PANES, libraryLayout(1196f, 650f))
        assertEquals("a small split window", LibraryLayout.LIST, libraryLayout(400f, 300f))
    }

    @Test fun aLastCardWithoutANeighbourTakesTheWholeRow() {
        assertTrue(takesWholeRow(index = 4, size = 5, columns = 2))
        assertFalse(takesWholeRow(index = 3, size = 4, columns = 2))
        assertFalse(takesWholeRow(index = 2, size = 5, columns = 2))
        assertFalse(takesWholeRow(index = 4, size = 5, columns = 1))
    }

    @Test fun sizesInNarrowPlacesHaveNoUselessDecimals() {
        assertEquals("1001 MB", shortSize("1000.99 MB"))
        assertEquals("518 MB", shortSize("517.69 MB"))
        assertEquals("21.48 MB", shortSize("21.48 MB"))
        assertEquals("2.05 GB", shortSize("2.05 GB"))
        assertEquals("other digits stay as they are", "٥١٧٫٦٩ MB", shortSize("٥١٧٫٦٩ MB"))
    }
}
