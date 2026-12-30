package com.ai.tinymodels.feature.imagegen

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ImageSafetyDownloadIntegrationTest {
    @Test fun studioRequiresDownloadedWeightsBeforeStartingAndStillChecksOutput() {
        val feature = File("src/main/java/com/ai/tinymodels/feature/imagegen")
        val service = feature.resolve("ImageGenerationService.kt").readText()
        val viewModel = feature.resolve("ImageGenerationViewModel.kt").readText()
        val server = File("src/main/java/com/ai/tinymodels/feature/server/AppServerExtras.kt").readText()
        val maker = feature.resolve("PictureMaker.kt").readText()
        for (caller in listOf(service, server)) {
            assertTrue("Safety check must happen before image generation", caller.indexOf("ImageSafetyWeights.isVerified") in 0 until caller.lastIndexOf("PictureMaker("))
        }
        assertTrue("Clients get checked pictures only", server.contains("check = true"))
        assertTrue(server.contains("explicitRequest(call.prompt)"))
        assertTrue(viewModel.contains("ImageSafetyWeights.isVerified"))
        assertTrue(service.contains("check = !run.benchmark"))
        assertTrue(maker.contains("if (check)") && maker.contains("requirePublishableOutput"))
        val gradle = File("build.gradle.kts").readText()
        assertFalse("The weights directory cannot be an Android asset source",
            gradle.contains("assets.directories += \"src/imageStudio/assets\""))
    }
}
