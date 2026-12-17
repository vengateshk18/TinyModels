package com.ai.tinymodels.core.imagegen

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
        val backend = SdCppImageBackend()
        try {
            runBlocking {
                try {
                    backend.load(manifest, fixture)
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
}
