package com.ai.tinymodels.core.imagegen

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageAccelerationContractTest {
    @Test fun nativeBuildHasOptInVulkanAndExplicitBackendSelection() {
        val cmake = File("src/main/cpp/imagegen/CMakeLists.txt").readText()
        val bridge = File("src/main/cpp/imagegen/sd_bridge.cpp").readText()
        assertTrue("Missing the experimental Android Vulkan build", "TINY_IMAGE_VULKAN" in cmake && "SD_VULKAN" in cmake)
        assertTrue("CPU and GPU must be explicitly selected", "sd_list_devices" in bridge && "\"backend\"" in bridge)
    }

    @Test fun accelerationRequiresBuildAndHardwareAndNeverChangesCpuBenchmarks() {
        assertTrue(ImageAccelerationPolicy.attemptGpu(true, true, true, false))
        org.junit.Assert.assertFalse(ImageAccelerationPolicy.attemptGpu(false, true, true, false))
        org.junit.Assert.assertFalse(ImageAccelerationPolicy.attemptGpu(true, false, true, false))
        org.junit.Assert.assertFalse(ImageAccelerationPolicy.attemptGpu(true, true, false, false))
        org.junit.Assert.assertFalse(ImageAccelerationPolicy.attemptGpu(true, true, true, true))
        val gpu = ImageBackendType.SDCPP_VULKAN
        assertTrue(ImageAccelerationPolicy.mayRetryOnCpu(gpu, ImageGenerationError.LowRam()))
        assertTrue(ImageAccelerationPolicy.mayRetryOnCpu(gpu, ImageGenerationError.NativeFailed(6)))
        listOf(ImageGenerationError.Cancelled(), ImageGenerationError.LowStorage(),
            ImageGenerationError.SafetyUnavailable(), ImageGenerationError.NativeFailed(ImageGenerationError.BUSY)).forEach {
            org.junit.Assert.assertFalse(ImageAccelerationPolicy.mayRetryOnCpu(gpu, it))
        }
        org.junit.Assert.assertFalse(ImageAccelerationPolicy.mayRetryOnCpu(ImageBackendType.SDCPP_CPU, ImageGenerationError.LowRam()))
    }

    @Test fun standardModelsOfferDpmSdeButDistilledModelsKeepTheirRecipe() {
        assertTrue("DPM++ 2M SDE must be available for normal diffusion models",
            "dpm++2m_sde" in ImageModelCatalog.find(ImageModelCatalog.SD15_ID)!!.samplers)
        assertTrue("Distilled model must retain its fixed sampler",
            ImageModelCatalog.find(ImageModelCatalog.SDXS_ID)!!.samplers == listOf("euler_a"))
    }
}
