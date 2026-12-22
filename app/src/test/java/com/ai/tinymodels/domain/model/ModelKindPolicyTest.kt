package com.ai.tinymodels.domain.model

import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelKindPolicyTest {
    private val details = ModelDetails(
        id = "example/checkpoint", author = null, pipelineTag = null, libraryName = null,
        tags = emptyList(), downloads = null, likes = null, lastModified = null,
        createdAt = null, siblings = listOf("weights.gguf"), usedStorage = null,
        sha = null, gated = null, disabled = false, widgetPrompts = emptyList(), baseModel = null,
    )

    @Test fun imageGgufIsNotAChatDownload() {
        assertTrue(details.copy(pipelineTag = "text-to-image").allRunnableFiles.isEmpty())
        assertTrue(details.copy(tags = listOf("stable-diffusion")).allRunnableFiles.isEmpty())
        assertTrue(details.copy(libraryName = "diffusers").allRunnableFiles.isEmpty())
    }

    @Test fun unclassifiedGgufIsNotAssumedToBeChat() {
        assertTrue(details.allRunnableFiles.isEmpty())
    }

    @Test fun positivelyIdentifiedTextIsStillRunnable() {
        assertEquals(listOf("weights.gguf"), details.copy(ggufArchitecture = "llama").allRunnableFiles)
        assertFalse(details.copy(pipelineTag = "text-generation").allRunnableFiles.isEmpty())
    }
    @Test fun exactPinnedImageRoutingAndWorkerGuard() {
        val manifest = ImageModelCatalog.entries.first()
        val url = java.net.URI(checkNotNull(manifest.files.single().downloadUrl))
        val path = url.path.trimStart('/').split('/', limit = 5)
        val pinned = details.copy(
            id = "${path[0]}/${path[1]}",
            sha = path[3],
            siblings = listOf(path[4], "other.gguf", "text.litertlm"),
            pipelineTag = "text-generation",
        )
        assertEquals(ModelKindPolicy.Kind.Image(manifest.id), ModelKindPolicy.kindOf(pinned, path[4]))
        assertEquals(ModelKindPolicy.Kind.Image(null), ModelKindPolicy.kindOf(pinned.copy(sha = "wrong"), path[4]))
        assertFalse(ModelKindPolicy.mayDownloadForChat(pinned, path[4]))
        assertFalse(ModelKindPolicy.mayDownloadForChat(pinned, "other.gguf"))
        assertTrue(ModelKindPolicy.mayDownloadForChat(pinned, "text.litertlm"))
    }

    @Test fun projectorAllowedOnlyAsCompanionToEligibleChat() {
        val vision = details.copy(
            pipelineTag = "image-text-to-text", siblings = listOf("weights.gguf", "mmproj.gguf"),
        )
        assertTrue(ModelKindPolicy.mayDownloadForChat(vision, "mmproj.gguf"))
        assertFalse(ModelKindPolicy.mayDownloadForChat(vision.copy(pipelineTag = "text-to-image"), "mmproj.gguf"))
    }
}
