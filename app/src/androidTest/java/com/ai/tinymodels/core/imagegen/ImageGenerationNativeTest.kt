package com.ai.tinymodels.core.imagegen

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Opt-in only, on an authorized arm64 test device. Stage the catalog's SDXS file in
 * no_backup/imagegen-test/ with its exact name, then pass -e imageGenerationSmoke true
 * to the test runner. Never downloads weights or reads the user's model/gallery folders.
 */
@RunWith(AndroidJUnit4::class)
class ImageGenerationNativeTest {
    @Test fun rendersPrivatePngThroughPackagedCpuLibrary() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("imageGenerationSmoke") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val manifest = requireNotNull(ImageModelCatalog.find(ImageModelCatalog.SDXS_ID))
        val fixture = File(app.noBackupFilesDir, "imagegen-test")
        manifest.verifyFiles(fixture).getOrThrow()
        val file = File.createTempFile("smoke-", ".png", app.cacheDir)
        val request = ImageGenerationRequest(
            prompt = "portrait of a lovely cat", negativePrompt = "blurry, 🌿, மங்கல்",
            steps = 1, guidanceScale = 1f, seed = 42,
        )
        assertFalse("CPU registry must not probe Vulkan", StableDiffusionBridge.vulkanRegisteredForTest())
        val backend = SdCppImageBackend()
        try {
            runBlocking {
                try {
                    backend.load(manifest, fixture)
                    assertFalse("CPU load must never register Vulkan", StableDiffusionBridge.vulkanRegisteredForTest())
                    val progress = backend.generate(request, file).toList()
                    assertEquals(1, progress.last().step)
                    assertTrue(progress.last().elapsedMs > 0)
                } finally {
                    backend.close()
                }
            }
            val bytes = file.readBytes().toString(Charsets.ISO_8859_1)
            assertTrue(!bytes.contains(request.prompt) && !bytes.contains("blurry"))
            val image = requireNotNull(BitmapFactory.decodeFile(file.absolutePath))
            try {
                assertEquals(512, image.width)
                assertEquals(512, image.height)
                val sample = (0 until 512 step 32).map { image.getPixel(it, it) }
                assertTrue("Unexpected flat output", sample.distinct().size > 1)
            } finally {
                image.recycle()
            }
        } finally {
            file.delete()
        }
    }
    /** Separate opt-in: a CPU fallback is a test failure, never falsely called GPU success. */
    @Test fun rendersPrivatePngThroughPackagedVulkanLibrary() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("imageVulkanSmoke") == "true")
        assertTrue("Build with imageStudioVulkan=true", com.ai.tinymodels.BuildConfig.IMAGE_STUDIO_VULKAN)
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(app.packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x00402000))
        val manifest = requireNotNull(ImageModelCatalog.find(ImageModelCatalog.SDXS_ID))
        val fixture = File(app.noBackupFilesDir, "imagegen-test")
        manifest.verifyFiles(fixture).getOrThrow()
        val request = ImageGenerationRequest("portrait of a lovely cat", steps = 1, guidanceScale = 1f, seed = 42)
        val cpu = File.createTempFile("smoke-cpu-", ".png", app.cacheDir)
        val gpu = File.createTempFile("smoke-gpu-", ".png", app.cacheDir)
        try {
            val times = runBlocking {
                suspend fun render(useGpu: Boolean, target: File): Long {
                    assertFalse("No leaked GPU registration", StableDiffusionBridge.vulkanRegisteredForTest())
                    val backend = SdCppImageBackend(useGpu, allowLoadFallback = false)
                    val started = System.nanoTime()
                    try {
                        backend.load(manifest, fixture)
                        assertEquals(if (useGpu) ImageBackendType.SDCPP_VULKAN else ImageBackendType.SDCPP_CPU, backend.type)
                        assertEquals(useGpu, StableDiffusionBridge.vulkanRegisteredForTest())
                        val progress = backend.generate(request, target).toList()
                        assertEquals(1, progress.last().step)
                    } finally {
                        backend.close()
                    }
                    assertFalse("Closing GPU must remove its registered device", StableDiffusionBridge.vulkanRegisteredForTest())
                    val image = requireNotNull(BitmapFactory.decodeFile(target.absolutePath))
                    try {
                        assertEquals(512, image.width)
                        assertEquals(512, image.height)
                        assertTrue("Unexpected flat output", (0 until 512 step 32).map { image.getPixel(it, it) }.distinct().size > 1)
                    } finally {
                        image.recycle()
                    }
                    return (System.nanoTime() - started) / 1_000_000
                }
                render(false, cpu) to render(true, gpu)
            }
            // One smoke run is not a performance guarantee; no production benchmark row is overwritten.
            println("TinyModels CPU vs hybrid Vulkan smoke: CPU=${times.first}ms Vulkan=${times.second}ms")
        } finally {
            cpu.delete()
            gpu.delete()
        }
    }
}
