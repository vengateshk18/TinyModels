package com.ai.tinymodels.feature.server

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ServerModelPresentationTest {
    @get:Rule val models = TemporaryFolder()

    @Test fun usesLocallyEmbeddedTitleWithoutLoadingWeights() {
        val row = modelFile("other/gemma-3n-E4B-GGUF", "gemma-Q4_K_M.gguf")
        File(models.root, row.fileName).writeBytes(ggufTitle("Gemma 3n E4B"))
        assertEquals("Gemma 3n E4B", serverCatalog(listOf(row)).single().name)
    }

    @Test fun readableRepositoryFallbackPreservesModelTerms() {
        val row = modelFile("other/Gemma-3n-E4B-GGUF", "unknown.litertlm")
        File(models.root, row.fileName).writeText("not a loaded runtime")
        assertEquals("Gemma 3n E4B GGUF", serverCatalog(listOf(row)).single().name)
    }

    @Test fun importedTitleKeepsCompleteBaseAndQuantization() {
        val row = modelFile("imported/generated-id", "My_E4B_Build_Q4_K_M.GGUF").copy(isImported = true)
        File(models.root, row.fileName).writeBytes(ggufTitle("Do not use an imported file's embedded alias"))
        assertEquals("My E4B Build Q4_K_M", serverCatalog(listOf(row)).single().name)
    }

    @Test fun sameTitleVariantsRetainExactFileIdentityAndPublicIds() {
        val a = modelFile("org/Gemma-E4B", "Gemma-Q4_K_M.gguf")
        val b = a.copy(fileName = "Gemma-Q8_0.gguf")
        listOf(a, b).forEach { File(models.root, it.fileName).writeBytes(ggufTitle("Gemma E4B")) }
        val catalog = serverCatalog(listOf(a, b))
        assertEquals(listOf("Gemma E4B", "Gemma E4B"), catalog.map { it.name })
        assertEquals(listOf("Q4_K_M", "Q8_0"), catalog.map { it.quantization })
        assertEquals(a, selectedServerModel(catalog, File(models.root, a.fileName).canonicalPath)?.file)
        assertEquals(b, selectedServerModel(catalog, File(models.root, b.fileName).canonicalPath)?.file)
        assertEquals(catalog.map { it.id }, catalog.map { ServerModel(it.file, it.path).id })
        assertNotEquals(catalog[0].id, catalog[1].id)
    }

    private fun modelFile(repo: String, name: String) = DownloadedModelFile(
        modelId = repo, fileName = name, status = FileDownloadStatus.DOWNLOADED,
        sizeBytes = 30L, localPath = models.root.path, error = null, format = ModelFormat.fromFileName(name),
    )

    private fun ggufTitle(value: String): ByteArray = ByteArrayOutputStream().apply {
        fun int(n: Int) = write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array())
        fun long(n: Long) = write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(n).array())
        fun string(s: String) { val bytes = s.toByteArray(); long(bytes.size.toLong()); write(bytes) }
        write("GGUF".toByteArray())
        int(3); long(0); long(1)
        string("general.name"); int(8); string(value)
    }.toByteArray()
}
