package com.ai.tinymodels.feature.models.screens

import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadedDetailFactsTest {
    private val mib = 1024L * 1024

    private fun file(modelId: String, name: String, imported: Boolean = false, size: Long = 236 * mib) = DownloadedModelFile(
        modelId = modelId, fileName = name, status = FileDownloadStatus.DOWNLOADED, sizeBytes = size,
        localPath = "/data/models", error = null, isImported = imported,
        format = if (name.endsWith(".gguf")) ModelFormat.GGUF else ModelFormat.LITERTLM,
    )

    @Test fun aDownloadedTextModelReadsItsFactsFromTheRepoAndFileName() {
        val facts = downloadedTextFacts(file("litert-community/LFM2.5-350M", "LFM2.5-350M_int4.litertlm"))
        assertEquals("LFM2.5-350M", facts.title)
        assertEquals("litert-community", facts.publisher)
        assertEquals("litert-community / LFM2.5-350M", facts.repoLabel)
        assertEquals("INT4", facts.quantization)
        assertEquals("350M", facts.parameters)
        assertEquals("https://huggingface.co/litert-community/LFM2.5-350M", facts.repoUrl)
    }

    @Test fun anImportedFileHasNoRepositoryAndIsNamedAfterTheFile() {
        val facts = downloadedTextFacts(file("Qwen3-1.7B-Q4_K_M", "Qwen3-1.7B-Q4_K_M.gguf", imported = true))
        assertEquals("Qwen3-1.7B-Q4_K_M", facts.title)
        assertNull(facts.publisher)
        assertNull(facts.repoLabel)
        assertNull(facts.repoUrl)
        assertEquals("Q4_K_M", facts.quantization)
        assertEquals("1.7B", facts.parameters)
    }

    @Test fun fitUsesTotalRamSoItDoesNotFlickerWithFreeMemory() {
        val phone = 8L * 1024 * mib
        assertEquals(DownloadedFit.FITS, downloadedTextFit(236 * mib, phone))
        assertEquals(DownloadedFit.TOO_LARGE, downloadedTextFit(7L * 1024 * mib, phone))
        assertEquals(DownloadedFit.UNKNOWN, downloadedTextFit(0, phone))
        assertEquals(DownloadedFit.UNKNOWN, downloadedTextFit(236 * mib, 0))
    }

    @Test fun aDownloadedImageModelShowsWhereItCameFromAndItsQuantization() {
        val sdxs = ImageModelCatalog.find(ImageModelCatalog.SDXS_ID)!!
        val facts = downloadedImageFacts(sdxs)
        assertEquals("concedo", facts.publisher)
        assertEquals("concedo/sdxs-512-tinySDdistilled-GGUF", facts.repo)
        assertEquals("3144d898", facts.shortRevision)
        assertEquals("Q8_0", facts.quantization)
        assertEquals("https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF", facts.repoUrl)
        assertEquals("6 GB", facts.recommendedRam)
    }

    @Test fun recommendedRamReadsLikeAPhoneSpec() {
        assertEquals("6 GB", ramGbLabel(6_144))
        assertEquals("7 GB", ramGbLabel(7_168))
        assertEquals("7.1 GB", ramGbLabel(7_232))
        assertEquals("7.5 GB", ramGbLabel(7_680))
    }
}
