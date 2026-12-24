package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioComposerTest {
    private fun model(id: String) = checkNotNull(ImageModelCatalog.find(id))

    @Test fun qualityOffersOnlyDistinctStepCountsInsideTheModelRange() {
        val dreamshaper = model(ImageModelCatalog.DREAMSHAPER_LCM_ID)
        assertEquals(listOf(StudioQuality.FAST, StudioQuality.BALANCED, StudioQuality.DETAILED), studioQualityOptions(dreamshaper))
        assertEquals(listOf(4, 6, 8), studioQualityOptions(dreamshaper).map { studioSteps(dreamshaper, it) })

        val tiny = model(ImageModelCatalog.TINY_SD_ID)
        val tinySteps = studioQualityOptions(tiny).map { studioSteps(tiny, it) }
        assertEquals(tinySteps.sorted(), tinySteps)
        assertTrue(tinySteps.all { it in tiny.minSteps..tiny.maxSteps })
        assertEquals(tiny.defaultSteps, studioSteps(tiny, StudioQuality.BALANCED))

        assertEquals(emptyList<StudioQuality>(), studioQualityOptions(model(ImageModelCatalog.SDXS_ID)))
        assertEquals(emptyList<StudioQuality>(), studioQualityOptions(model(ImageModelCatalog.LCM_ID)))
        assertEquals(4, studioSteps(model(ImageModelCatalog.LCM_ID), StudioQuality.DETAILED))
    }

    @Test fun reusingAnImageRestoresTheClosestQuality() {
        val dreamshaper = model(ImageModelCatalog.DREAMSHAPER_LCM_ID)
        assertEquals(StudioQuality.FAST, studioQualityFor(dreamshaper, 4))
        assertEquals(StudioQuality.BALANCED, studioQualityFor(dreamshaper, 7))
        assertEquals(StudioQuality.DETAILED, studioQualityFor(dreamshaper, 8))
        assertEquals(StudioQuality.DETAILED, studioQualityFor(dreamshaper, 50))
        assertEquals(StudioQuality.BALANCED, studioQualityFor(model(ImageModelCatalog.SDXS_ID), 1))
    }

    @Test fun styleAppendsItsDescriptionOnceAndNeverExceedsThePromptLimit() {
        assertEquals("a red fox", studioStyledPrompt("  a red fox ", StudioStyle.NONE))
        val photo = studioStyledPrompt("a red fox.", StudioStyle.PHOTO)
        assertTrue(photo.startsWith("a red fox, "))
        assertTrue(photo.endsWith(StudioStyle.PHOTO.modifiers))
        assertEquals(photo, studioStyledPrompt(photo, StudioStyle.PHOTO))
        assertEquals("", studioStyledPrompt("   ", StudioStyle.ANIME))
        val long = "x".repeat(4096)
        assertEquals(long, studioStyledPrompt(long, StudioStyle.WATERCOLOR))
        for (style in StudioStyle.entries) {
            assertTrue(style.name, style.modifiers.length < 200 && '\u0000' !in style.modifiers)
        }
    }

    @Test fun promptIdeasAreShortReadableExamples() {
        assertTrue(STUDIO_PROMPT_IDEAS.size >= 8)
        assertTrue(STUDIO_PROMPT_IDEAS.all { it.isNotBlank() && it.length <= 80 })
        assertEquals(STUDIO_PROMPT_IDEAS.size, STUDIO_PROMPT_IDEAS.toSet().size)
    }

    @Test fun theRequestCarriesStyleAndQualityButBenchmarksStayComparable() {
        val dreamshaper = model(ImageModelCatalog.DREAMSHAPER_LCM_ID)
        val request = studioRequest(
            dreamshaper, prompt = " a red fox ", seedText = "42",
            quality = StudioQuality.DETAILED, style = StudioStyle.WATERCOLOR, benchmark = false,
        )
        assertEquals(studioStyledPrompt("a red fox", StudioStyle.WATERCOLOR), request.prompt)
        assertEquals(8, request.steps)
        assertEquals(42L, request.seed)
        assertEquals("lcm", request.sampler)
        assertEquals(1f, request.guidanceScale)
        assertEquals(512 to 512, request.width to request.height)
        assertEquals("", request.negativePrompt)

        val benchmark = studioRequest(
            dreamshaper, prompt = "ignored", seedText = "7",
            quality = StudioQuality.FAST, style = StudioStyle.ANIME, benchmark = true,
        )
        assertEquals(ImageGenerationViewModel.BENCHMARK_PROMPT, benchmark.prompt)
        assertEquals(dreamshaper.defaultSteps, benchmark.steps)
        assertEquals(42L, benchmark.seed)

        val random = studioRequest(
            dreamshaper, prompt = "fox", seedText = "", quality = StudioQuality.BALANCED,
            style = StudioStyle.NONE, benchmark = false, random = Random(3),
        )
        assertTrue(random.seed in 0L..Int.MAX_VALUE.toLong())
        assertEquals(-1L, studioRequest(dreamshaper, "fox", "99999999999", StudioQuality.BALANCED, StudioStyle.NONE, false).seed)
        assertEquals(dreamshaper.defaultGuidance, random.guidanceScale)
    }

    @Test fun `a slow phone gets enough time for every step`() {
        val quick = studioTimeLimitMs(ImageGenerationRequest("x", steps = 4, guidanceScale = 1f))
        val slow = studioTimeLimitMs(ImageGenerationRequest("x", steps = 30, guidanceScale = 7.5f))
        assertTrue(quick >= 5 * 60_000L)
        // Guidance runs the model twice for each step: 60 runs of 15 seconds, plus loading.
        assertTrue(slow >= 5 * 60_000L + 60 * 15_000L)
        assertTrue(slow <= 2 * 60 * 60_000L)
    }
}
