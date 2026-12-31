package com.ai.tinymodels.feature.benchmark

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class BenchmarkFilesTest {
    private fun file(name: String) = DownloadedModelFile("repo/model", name, FileDownloadStatus.DOWNLOADED, 10L, "/models", null)

    @Test fun `a photo reader is not offered for a speed test`() {
        val offered = benchmarkFiles(listOf(file("model-Q4.gguf"), file("mmproj-model-f16.gguf"), file("small.litertlm")))
        assertEquals(listOf("model-Q4.gguf", "small.litertlm"), offered.map { it.fileName })
    }
}
