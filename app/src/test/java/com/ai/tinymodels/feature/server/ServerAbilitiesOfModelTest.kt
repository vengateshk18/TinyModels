package com.ai.tinymodels.feature.server

import com.ai.tinymodels.core.imagegen.ImageGenerationError
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelFormat
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ServerAbilitiesOfModelTest {
    @get:Rule val files = TemporaryFolder()
    private fun model(name: String) = File(files.root, name).apply { writeText("x") }.let {
        ServerModel(DownloadedModelFile("repo", name, FileDownloadStatus.DOWNLOADED, 1, files.root.path, null, format = ModelFormat.GGUF), it.path)
    }

    @Test fun `downloads alone promise nothing about the chat model`() {
        val base = ServerAbilities(voices = true)
        assertEquals(base, base.with(null))
    }

    @Test fun `a model that thinks is known by its name`() {
        assertTrue(ServerAbilities().with(model("Qwen3-1.7B-Q4.gguf")).thinking)
        assertFalse(ServerAbilities().with(model("gemma-3-1b.gguf")).thinking)
    }

    @Test fun `photos need the model's photo file`() {
        val chat = model("lfm-vl-450m-Q4_0.gguf")
        assertFalse(ServerAbilities().with(chat).photos)
        model("mmproj-lfm-vl-450m-f16.gguf")
        assertTrue(ServerAbilities().with(chat).photos)
    }

    @Test fun `every image model has a name clients can use`() =
        assertEquals("hub-owner-repo-file.gguf", apiModelId("hub:owner/repo/file.gguf"))

    @Test fun `a blocked picture is the client's problem, low memory is the phone's`() {
        assertEquals(400, ImageGenerationError.OutputBlocked().apiError().status)
        assertEquals(503, ImageGenerationError.LowRam().apiError().status)
    }
}
