package com.ai.tinymodels.feature.models

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFeed
import com.ai.tinymodels.domain.model.ModelFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsListOptionsTest {
    private fun file(modelId: String, name: String) =
        DownloadedModelFile(modelId, name, FileDownloadStatus.DOWNLOADED, 1L, "/x", null)

    private val files = listOf(
        file("google/gemma-3n-E2B-it-litert-lm", "gemma-3n-E2B-it-int4.litertlm"),
        file("Qwen/Qwen3-0.6B-GGUF", "Qwen3-0.6B-Q4_K_M.gguf"),
    )

    @Test fun downloadedSearchMatchesFileOrModelNamesIgnoringCase() {
        assertEquals(files, ModelsListOptions.searchDownloaded(files, "  "))
        assertEquals(listOf(files[1]), ModelsListOptions.searchDownloaded(files, "qwen"))
        assertEquals(listOf(files[0]), ModelsListOptions.searchDownloaded(files, "INT4"))
        assertEquals(listOf(files[0]), ModelsListOptions.searchDownloaded(files, "google/"))
        assertTrue(ModelsListOptions.searchDownloaded(files, "llama").isEmpty())
    }

    @Test fun theFilterIconShowsADotOnlyWhenSomethingDiffersFromTheDefault() {
        assertFalse(ModelsListOptions.filtered(ModelFilter.ALL, null))
        assertTrue(ModelsListOptions.filtered(ModelFilter.entries.last(), null))
        assertTrue(ModelsListOptions.filtered(ModelFilter.ALL, "gguf"))
        assertFalse(ModelsListOptions.sorted(ModelFeed.POPULAR))
        assertTrue(ModelsListOptions.sorted(ModelFeed.entries.first { it != ModelFeed.POPULAR }))
    }
}
