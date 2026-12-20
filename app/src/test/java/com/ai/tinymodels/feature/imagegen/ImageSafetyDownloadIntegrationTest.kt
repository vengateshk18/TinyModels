package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ImageSafetyDownloadIntegrationTest {
    @Test fun studioRequiresDownloadedWeightsBeforeStartingAndStillChecksOutput() {
        val feature = File("src/main/java/com/ai/tinymodels/feature/imagegen")
        val service = feature.resolve("ImageGenerationService.kt").readText()
        val viewModel = feature.resolve("ImageGenerationViewModel.kt").readText()
        assertTrue("Safety check must happen before image generation", service.indexOf("ImageSafetyWeights.isVerified") in 0 until service.indexOf("engine.load"))
        assertTrue(viewModel.contains("ImageSafetyWeights.isVerified"))
        assertTrue(service.contains("requirePublishableOutput"))
        val gradle = File("build.gradle.kts").readText()
        assertFalse("The weights directory cannot be an Android asset source",
            gradle.contains("assets.directories += \"src/imageStudio/assets\""))
    }
}
