package com.ai.tinymodels.feature.models

import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.feature.models.screens.DownloadedTextFileUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadedTextFileUseTest {
    private fun file(name: String, directory: String? = "/models/demo") =
        DownloadedModelFile("demo/id", name, FileDownloadStatus.DOWNLOADED, 512, directory, null)

    @Test fun `chat opens with a preferred repo while serve opens the exact selected file`() {
        val use = DownloadedTextFileUse.forFile(file("variants/chat-q4.GGUF"))
        assertEquals(DownloadedTextFileUse.Kind.CHAT, use.kind)
        assertEquals("/models/demo/chat-q4.GGUF", use.servePath)
        assertEquals(DownloadedTextFileUse.Kind.CHAT, DownloadedTextFileUse.forFile(file("chat.litertlm", null)).kind)
        assertNull(DownloadedTextFileUse.forFile(file("chat.litertlm", null)).servePath)
    }

    @Test fun `companion and legacy formats never offer chat or server`() {
        for ((name, kind) in listOf(
            "vision-mmproj.gguf" to DownloadedTextFileUse.Kind.PROJECTOR,
            "legacy.task" to DownloadedTextFileUse.Kind.UNSUPPORTED,
            "legacy.tflite" to DownloadedTextFileUse.Kind.UNSUPPORTED,
        )) {
            val use = DownloadedTextFileUse.forFile(file(name))
            assertEquals(kind, use.kind)
            assertNull(use.servePath)
        }
    }
}
