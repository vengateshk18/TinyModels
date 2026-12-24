package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioHubRuntimeWiringTest {
    @Test fun studioSelectionAndReuseResolveInstalledHubManifests() {
        val root = File("src/main/java/com/ai/tinymodels/feature/imagegen")
        val viewModel = root.resolve("ImageGenerationViewModel.kt").readText()
        val screen = root.resolve("ImageStudioScreen.kt").readText()
        assertTrue(viewModel.contains("rows.map { it.manifest }"))
        assertTrue(viewModel.contains("models.resolveManifest(it.modelId)"))
        assertTrue(screen.contains("models = vm.installedManifests"))
    }

    @Test fun downloadsAndImportsOnlyNeedStorageWhileGenerationStillChecksRam() {
        val repository = File("src/main/java/com/ai/tinymodels/data/imagegen/ImageModelRepository.kt").readText()
        assertTrue(!repository.contains("ImageModelTransferIssue.LOW_RAM"))
        val service = File("src/main/java/com/ai/tinymodels/feature/imagegen/ImageGenerationService.kt").readText()
        assertTrue(service.contains("ImageModelFit.INSUFFICIENT_RAM, ImageModelFit.LOW_HEADROOM -> throw ImageGenerationError.LowRam()"))
    }
}
