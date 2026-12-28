package com.ai.tinymodels.core.imagegen

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression contracts for the release gate; behavior tests also exercise the real guard. */
class ImageGpuRecoveryContractTest {
    private val root = File("src/main")
    private fun code(path: String) = root.resolve("java/com/ai/tinymodels/$path").readText()

    @Test fun processorPreferenceIsNotPartOfAnImageRecipe() {
        assertFalse("An old picture must not change the device processor",
            "preferVulkan" in code("core/imagegen/ImageGenerationRequestPolicy.kt"))
        assertFalse("Resetting model settings must not change the processor",
            "preferVulkan" in code("feature/imagegen/StudioSettings.kt"))
        assertTrue("Persist CPU choice", "imagePreferVulkan" in code("domain/model/AppSettings.kt"))
    }

    @Test fun cpuRegistryMustNotAutomaticallyDiscoverVulkan() {
        assertTrue("The registry translation unit must never auto-register Vulkan",
            "-UGGML_USE_VULKAN" in root.resolve("cpp/imagegen/CMakeLists.txt").readText())
        val bridge = root.resolve("cpp/imagegen/sd_bridge.cpp").readText()
        assertTrue("Only the explicit GPU attempt may register Vulkan", "ggml_backend_register" in bridge)
        assertTrue("CPU fallback must not enumerate the failed GPU", "ggml_backend_unload" in bridge)
    }

    @Test fun theChoiceIsKeptAndExplainedWhileTheGpuIsBlocked() {
        val vm = code("feature/imagegen/ImageGenerationViewModel.kt")
        assertFalse("Auto must not jump back to CPU", "enabled && !gpuRecovery" in vm)
        assertTrue("Say why the CPU is used", "gpuNotice" in code("feature/imagegen/StudioSettingsCards.kt"))
    }

    @Test fun thePhoneStaysAwakeForTheWholeRun() {
        val render = code("feature/imagegen/ImageGenerationService.kt").substringAfter("private suspend fun render(").substringBefore("private fun done(")
        assertTrue("Released once, at the very end", render.split("wake.release()").size == 2)
        assertTrue("Awake before the model is looked up", render.indexOf("wake.acquire(") < render.indexOf("withInstalledModel("))
        assertTrue("Stop ends one picture, not the run", "onePicture" in render)
    }

    @Test fun serviceMustUseProcessRecoveryAndSeparateDeadlines() {
        val service = code("feature/imagegen/ImageGenerationService.kt")
        assertTrue("A GPU failure must survive the next picture and request", "gpuRecovery" in service)
        assertTrue("GPU timeout should return to the CPU retry", "withTimeoutOrNull" in service)
        assertTrue("GPU needs its own memory budget", "hasGpuHeadroom" in service)
    }
}
