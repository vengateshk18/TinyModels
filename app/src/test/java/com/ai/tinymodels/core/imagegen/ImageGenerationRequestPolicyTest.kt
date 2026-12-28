package com.ai.tinymodels.core.imagegen

import com.ai.tinymodels.domain.model.ImageModelFamily
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageGenerationRequestPolicyTest {
    private val request = ImageGenerationRequest(prompt = "Sunrise", seed = 42)
    private val model = testManifest()

    @Test fun highResolutionRequiresExplicitSupportAndEnoughRam() {
        val large = request.copy(width = 1024, height = 1024)
        val supported = model.copy(highResolutionRamMb = mapOf(1024 to 8192))
        assertEquals(ClampResult.Blocked(RequestIssue.LOW_RAM), clampRequest(large, supported, 3072))
        assertEquals(ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE), clampRequest(large, model, 8192))
        assertEquals(ClampResult.Ready(large), clampRequest(large, supported, 8192))
        assertEquals(ClampResult.Blocked(RequestIssue.LOW_RAM), clampRequest(request, model, 3071))
    }

    @Test fun oneStepModelForcesGuidanceAndStepsWithAnExplanation() {
        val tiny = model.copy(
            family = ImageModelFamily.SDXS, minSteps = 1, maxSteps = 1,
            defaultSteps = 1, defaultGuidance = 1f, requiresGuidanceOne = true,
        )
        val adjusted = request.copy(steps = 1, guidanceScale = 1f)
        assertEquals(
            ClampResult.Ready(adjusted, setOf(RequestIssue.ONE_STEP_MODEL)),
            clampRequest(request, tiny, 3072),
        )
        assertEquals(ClampResult.Ready(adjusted), clampRequest(adjusted, tiny, 3072))
    }

    @Test fun nonAlignedDimensionsRoundDownWithNotesAndPreserveSeed() {
        val adjusted = request.copy(width = 448, height = 384, guidanceScale = 20f, steps = 2)
        val original = request.copy(width = 500, height = 395, guidanceScale = 21f, steps = -1)
        assertEquals(
            ClampResult.Ready(adjusted, setOf(RequestIssue.SIZE, RequestIssue.STEPS, RequestIssue.GUIDANCE)),
            clampRequest(original, model, 3072),
        )
        assertEquals(ClampResult.Ready(adjusted), clampRequest(adjusted, model, 3072))
        assertEquals(
            ClampResult.Ready(request.copy(steps = 50, guidanceScale = 1f),
                setOf(RequestIssue.STEPS, RequestIssue.GUIDANCE)),
            clampRequest(request.copy(steps = 80, guidanceScale = 0f), model, 3072),
        )
    }


    @Test fun lcmModelKeepsValidatedMultiStepRangeWithFixedGuidance() {
        val model = model.copy(
            family = ImageModelFamily.SD15_LCM, minSteps = 4, maxSteps = 8,
            defaultSteps = 4, defaultGuidance = 1f, requiresGuidanceOne = true, defaultSampler = "lcm",
        )
        val standard = request.copy(sampler = "lcm")
        val expected = standard.copy(steps = 8, guidanceScale = 1f)
        assertEquals(ClampResult.Ready(expected, setOf(RequestIssue.STEPS, RequestIssue.GUIDANCE)),
            clampRequest(standard, model, 3072))
        val selected = standard.copy(steps = 4, guidanceScale = 1f)
        assertEquals(ClampResult.Ready(selected), clampRequest(selected, model, 3072))
        assertEquals(ClampResult.Ready(selected.copy(width = 384)), clampRequest(selected.copy(width = 384), model, 3072))
    }

    @Test fun bothModelFamiliesRejectSamplerMismatchInsteadOfSilentlyReplacingIt() {
        val lcm = model.copy(
            family = ImageModelFamily.SD15_LCM, minSteps = 4, maxSteps = 4,
            defaultSteps = 4, defaultGuidance = 1f, requiresGuidanceOne = true, defaultSampler = "lcm",
        )
        assertEquals(ClampResult.Blocked(RequestIssue.INVALID_REQUEST), clampRequest(request, lcm, 3072))
        assertEquals(ClampResult.Blocked(RequestIssue.INVALID_REQUEST),
            clampRequest(request.copy(sampler = "lcm"), model, 3072))
        assertEquals(ClampResult.Blocked(RequestIssue.INVALID_MODEL),
            clampRequest(request.copy(sampler = "lcm"), lcm.copy(defaultSampler = "euler_a"), 3072))
    }

    @Test fun tallPicturesNeedALargePhoneAndAModelWithSeveralSteps() {
        val tall = request.copy(width = 512, height = 768)
        assertEquals(ClampResult.Blocked(RequestIssue.LOW_RAM), clampRequest(tall, model, 8_000))
        assertEquals(ClampResult.Ready(tall), clampRequest(tall, model, 11_000))
        assertEquals(ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE),
            clampRequest(tall.copy(height = 832), model, 11_000))
        val oneStep = model.copy(family = ImageModelFamily.SDXS, minSteps = 1, maxSteps = 1,
            defaultSteps = 1, defaultGuidance = 1f, requiresGuidanceOne = true)
        assertEquals(ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE),
            clampRequest(tall.copy(steps = 1, guidanceScale = 1f), oneStep, 11_000))
    }

    @Test fun onlySamplersThatSuitTheModelAreAccepted() {
        listOf("euler_a", "euler", "dpm++2m", "dpm++2m_sde").forEach { sampler ->
            val chosen = request.copy(sampler = sampler, scheduler = "karras", clipSkip = 2)
            assertEquals(ClampResult.Ready(chosen), clampRequest(chosen, model, 3072))
        }
        listOf(request.copy(scheduler = "lcm"), request.copy(clipSkip = 5), request.copy(clipSkip = -1)).forEach {
            assertEquals(ClampResult.Blocked(RequestIssue.INVALID_REQUEST), clampRequest(it, model, 3072))
        }
        val lcm = model.copy(family = ImageModelFamily.SD15_LCM, minSteps = 4, maxSteps = 8,
            defaultSteps = 4, defaultGuidance = 1f, requiresGuidanceOne = true, defaultSampler = "lcm")
        assertEquals(ClampResult.Blocked(RequestIssue.INVALID_REQUEST),
            clampRequest(request.copy(sampler = "lcm", scheduler = "karras", steps = 4, guidanceScale = 1f), lcm, 3072))
    }

    @Test fun aStartPictureMustMatchTheSizeAndTheModel() {
        val pixels = ByteArray(512 * 512 * 3)
        val good = request.copy(startImage = StartImage(pixels, .6f))
        assertEquals(ClampResult.Ready(good), clampRequest(good, model, 3072))
        listOf(StartImage(ByteArray(3), .6f), StartImage(pixels, 0f), StartImage(pixels, 1.1f), StartImage(pixels, Float.NaN)).forEach {
            assertEquals(ClampResult.Blocked(RequestIssue.INVALID_REQUEST),
                clampRequest(request.copy(startImage = it), model, 3072))
        }
        val oneStep = model.copy(family = ImageModelFamily.SDXS, minSteps = 1, maxSteps = 1,
            defaultSteps = 1, defaultGuidance = 1f, requiresGuidanceOne = true)
        assertEquals(ClampResult.Blocked(RequestIssue.INVALID_REQUEST),
            clampRequest(good.copy(steps = 1, guidanceScale = 1f), oneStep, 3072))
    }

    @Test fun invalidInputsDoNotReachNativeCode() {
        listOf(-1, 0, 63, Int.MAX_VALUE).forEach {
            assertEquals(ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE),
                clampRequest(request.copy(height = it), model, 3072))
        }
        listOf(
            request.copy(prompt = "  "), request.copy(guidanceScale = Float.NaN),
            request.copy(negativePrompt = "x\u0000"), request.copy(sampler = "nope"),
        ).forEach {
            assertEquals(ClampResult.Blocked(RequestIssue.INVALID_REQUEST), clampRequest(it, model, 3072))
        }
        assertEquals(ClampResult.Blocked(RequestIssue.INVALID_MODEL),
            clampRequest(request, model.copy(minSteps = 500), 3072))
    }
}
