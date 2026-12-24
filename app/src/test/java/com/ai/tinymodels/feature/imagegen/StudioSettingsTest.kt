package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ClampResult
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.clampRequest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioSettingsTest {
    private fun model(id: String) = checkNotNull(ImageModelCatalog.find(id))
    private val sd15 = model(ImageModelCatalog.SD15_ID)
    private val lcm = model(ImageModelCatalog.DREAMSHAPER_LCM_ID)
    private val sdxs = model(ImageModelCatalog.SDXS_ID)
    private val everything = StudioSettings(
        negative = " blurry, extra fingers ", shape = StudioShape.PORTRAIT, steps = 35, guidance = 9.5f,
        sampler = "dpm++2m", karras = true, clipSkip = 2, lowMemory = true
    )

    private fun request(model: com.ai.tinymodels.core.imagegen.ImageModelManifest, settings: StudioSettings) =
        studioRequest(model, "a fox", "7", StudioQuality.BALANCED, StudioStyle.NONE, false, settings = settings)

    @Test
    fun `every chosen setting reaches a model that supports it`() {
        val request = request(sd15, everything)
        assertEquals("blurry, extra fingers", request.negativePrompt)
        assertEquals(384 to 512, request.width to request.height)
        assertEquals(35, request.steps)
        assertEquals(9.5f, request.guidanceScale)
        assertEquals("dpm++2m" to "karras", request.sampler to request.scheduler)
        assertEquals(2, request.clipSkip)
        assertTrue(request.tiledDecode)
    }

    @Test
    fun `settings a model cannot use never make its request invalid`() {
        for (model in ImageModelCatalog.entries) for (shape in StudioShape.entries.filter { !it.large }) {
            val request = request(model, everything.copy(shape = shape, steps = 99, guidance = 50f))
            assertEquals(model.id, ClampResult.Ready(request), clampRequest(request, model, 12_000))
        }
        assertEquals("", request(lcm, everything).negativePrompt)
        assertEquals("lcm" to "discrete", request(lcm, everything).run { sampler to scheduler })
        assertEquals(1f, request(sdxs, everything).guidanceScale)
    }

    @Test
    fun `without guidance the engine ignores what to avoid so it is not sent`() {
        assertEquals("", request(sd15, everything.copy(guidance = 1f)).negativePrompt)
        assertTrue(usesNegative(sd15, 7f))
        assertFalse(usesNegative(sd15, 1f))
        assertFalse(usesNegative(lcm, 1f))
    }

    @Test
    fun `tall pictures are offered on large phones only and always decode in parts`() {
        assertEquals(listOf(StudioShape.SQUARE, StudioShape.PORTRAIT, StudioShape.LANDSCAPE), studioShapes(sd15, 7_400))
        assertEquals(StudioShape.entries, studioShapes(sd15, 11_000))
        assertFalse(StudioShape.TALL in studioShapes(sdxs, 11_000))
        val tall = request(sd15, StudioSettings(shape = StudioShape.TALL))
        assertEquals(512 to 768, tall.width to tall.height)
        assertTrue(tall.tiledDecode)
    }

    @Test
    fun `a benchmark ignores every setting`() {
        val plain = studioRequest(sd15, "x", "1", StudioQuality.FAST, StudioStyle.NONE, true)
        assertEquals(plain, studioRequest(sd15, "x", "1", StudioQuality.FAST, StudioStyle.NONE, true, settings = everything))
    }

    @Test
    fun `changed settings are counted so the closed card can show them`() {
        assertEquals(0, StudioSettings().changes(sd15))
        assertEquals(0, StudioSettings(negative = "  ").changes(sd15))
        assertEquals(7, everything.changes(sd15))
        // Only what this model really uses counts.
        assertEquals(3, everything.changes(sdxs))
    }

    @Test
    fun `slow work gets enough time to finish`() {
        val quick = studioTimeLimitMs(request(lcm, StudioSettings()))
        val slow = studioTimeLimitMs(request(sd15, StudioSettings(steps = 50)))
        assertTrue(quick >= 5 * 60_000L)
        assertTrue(slow > quick * 4)
        assertTrue(slow <= 2 * 60 * 60_000L)
    }

    @Test
    fun `a photo is cropped around its middle to the picture's shape`() {
        assertEquals(CropBox(250, 0, 500, 500), centerCrop(1000, 500, 512, 512))
        assertEquals(CropBox(0, 0, 750, 1000), centerCrop(750, 1000, 384, 512))
        assertEquals(CropBox(0, 125, 1000, 750), centerCrop(1000, 1000, 512, 384))
    }

    @Test
    fun `pixels are sent as plain red green blue`() {
        assertArrayEquals(byteArrayOf(1, 2, 3, -1, 0, 16), rgbBytes(intArrayOf(0xFF010203.toInt(), 0x80FF0010.toInt())))
    }

    @Test
    fun `using a picture again brings its settings back`() {
        assertEquals(everything.copy(negative = "blurry, extra fingers"), request(sd15, everything).studioSettings(sd15))
        assertEquals(StudioSettings(), request(sd15, StudioSettings()).studioSettings(sd15))
        val tall = StudioSettings(shape = StudioShape.TALL)
        assertEquals(tall, request(sd15, tall).studioSettings(sd15))
    }
}
