package com.ai.tinymodels.feature.models.downloaded

import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.data.imagegen.PictureUse
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.feature.server.ServerModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibrarySourcesTest {
    @get:Rule val temp = TemporaryFolder()

    private fun file(id: String, name: String, size: Long = 100, imported: Boolean = false) = DownloadedModelFile(
        id, name, FileDownloadStatus.DOWNLOADED, size, temp.root.path, null, imported, ModelFormat.fromFileName(name)
    ).also { File(temp.root, name).writeText("x") }

    private fun parent(id: String, tag: String?) = DownloadedModel(id, null, null, tag, temp.root.path, 5)

    private fun build(files: List<DownloadedModelFile>, tag: String? = "text-generation", loaded: String? = null, serving: String? = null) =
        textModels(files, files.map { parent(it.modelId, tag) }, mapOf("Qwen/Qwen3-1.7B-GGUF" to ModelUse(9, 2, 7f)), loaded, serving)

    private val qwen get() = file("Qwen/Qwen3-1.7B-GGUF", "Qwen3-1.7B-Q4_K_M.gguf")

    @Test fun aTextModelCarriesEverythingTheCardShows() {
        val model = build(listOf(qwen)).single()
        assertEquals("Qwen3 1.7B", model.name)
        assertEquals("Qwen", model.maker)
        assertEquals("1.7B", model.parameters)
        assertEquals("Q4_K_M", model.quantization)
        assertTrue(model.thinking)
        assertEquals(ModelUse(9, 2, 7f), model.use)
        assertTrue("the file's own date", model.addedAt > 5)
        assertEquals(TextModelState.IDLE, model.state)
    }

    @Test fun anImportedFileHasNoMaker() =
        assertNull(build(listOf(file("My/model", "My_model-Q4_K_M.gguf", imported = true))).single().maker)

    @Test fun servingSaysMoreThanBeingInMemory() {
        val file = qwen
        assertEquals(TextModelState.IN_MEMORY, build(listOf(file), loaded = file.modelId).single().state)
        val id = ServerModel(file, "").id
        assertEquals(TextModelState.SERVING, build(listOf(file), loaded = file.modelId, serving = id).single().state)
    }

    @Test fun aModelForPhotosWithoutItsReaderIsMarked() {
        val file = file("hf/SmolVLM2-GGUF", "SmolVLM2-Q8_0.gguf")
        assertEquals(PhotoReader.MISSING, build(listOf(file), tag = "image-text-to-text").single().photos)
        val reader = file("hf/SmolVLM2-GGUF", "mmproj-SmolVLM2-Q8_0.gguf", 9)
        val joined = build(listOf(file, reader), tag = "image-text-to-text").single()
        assertEquals(PhotoReader.READY, joined.photos)
        assertEquals(109L, joined.bytes)
    }

    @Test fun picturesKnowTheirNewestImageAndSpeed() {
        val model = ImageModel(checkNotNull(ImageModelCatalog.find(ImageModelCatalog.SDXS_ID)), 5)
        val use = PictureUse(model.id, 3, 77, File("new.png"), 50_000)
        val picture = pictureModels(listOf(model), listOf(use), working = model.id) { "SDXS" }.single()
        assertEquals("SDXS" to "concedo", picture.name to picture.maker)
        assertEquals(File("new.png"), picture.cover)
        assertEquals(ModelUse(77, 3, .02f), picture.use)
        assertTrue(picture.working)
        val unused = pictureModels(listOf(model), emptyList(), working = null) { "SDXS" }.single()
        assertEquals(ModelUse(), unused.use)
    }

    @Test fun imageFilesInChatStorageAreNotListedAsTextModels() {
        val files = build(listOf(qwen, file("x/sd", "sd-q8_0.gguf")))
        val library = DownloadedLibrary(files, emptyList(), emptyList(), emptyList(), 1).withoutFiles(setOf("x/sd" to "sd-q8_0.gguf"))
        assertEquals(listOf("Qwen3 1.7B"), library.texts.map { it.name })
    }

    /** A header with these entries and no weights. */
    private fun gguf(name: String, vararg entries: Pair<String, Any>) {
        val out = java.nio.ByteBuffer.allocate(4096).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        fun text(value: String) { out.putLong(value.length.toLong()); out.put(value.toByteArray()) }
        out.putInt(0x46554747).putInt(3).putLong(0).putLong(entries.size.toLong())
        for ((key, value) in entries) { text(key); if (value is Int) out.putInt(4).putInt(value) else { out.putInt(8); text(value as String) } }
        File(temp.root, name).writeBytes(out.array().copyOf(out.position()))
    }

    @Test fun aVeryLongContextAndTheSizeInTheFileAreShown() {
        val row = file("me/Medra-GGUF", "Medra-i1.gguf")
        gguf("Medra-i1.gguf", "general.architecture" to "lfm3", "lfm3.context_length" to 262_144, "general.size_label" to "4B")
        val model = build(listOf(row)).single()
        assertEquals("256K", model.context)
        assertEquals("4B", model.parameters)
    }

    @Test fun communityPictureModelsGetAReadableName() {
        assertEquals("DreamShaper8 LCM", friendlyPictureName("DreamShaper8_LCM_q4_0"))
        assertEquals("SDXS-512 DreamShaper Q8", friendlyPictureName("SDXS-512 DreamShaper Q8"))
    }
}
