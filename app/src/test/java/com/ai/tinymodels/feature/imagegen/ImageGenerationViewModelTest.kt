package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ImageFileRole
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.core.imagegen.ImageModelFile
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.domain.model.ImageModelFamily
import org.junit.Assert.*
import org.junit.Test

/** The queue drives both the screen's state and the service's acquisition/save gates. */
class ImageGenerationViewModelTest {
    private val sessions = StudioSessions()
    private val model = ImageModelManifest(
        id = "sdxs", displayNameRes = 1, family = ImageModelFamily.SDXS,
        license = "test", files = listOf(ImageModelFile("weights.gguf", 1, "a".repeat(64), ImageFileRole.CHECKPOINT)),
        defaultWidth = 512, defaultHeight = 512, minSteps = 1, maxSteps = 1,
        defaultSteps = 1, defaultGuidance = 1f, requiresGuidanceOne = true, minRamMb = 4096
    )
    private val request = ImageGenerationRequest("mountain", steps = 1, guidanceScale = 1f, seed = 93)

    @Test fun blockedPolicyNeverStartsService() {
        var started = false
        sessions.start(model, request, 3000, false) { started = true }
        assertFalse(started)
        assertEquals(StudioState.Failed(StudioError.LOW_RAM), sessions.state.value)
    }

    @Test fun cancellingDuringGenerationPreventsSavingUntilNativeHasDrained() {
        val id = start()
        assertEquals(request, sessions.claim(id)?.request)
        sessions.progress(id, 0)
        var cancels = 0
        sessions.onCancel(id) { cancels++ }
        sessions.cancel(id)
        sessions.cancel(id)
        assertEquals(1, cancels)
        sessions.progress(id, 1)
        assertFalse(sessions.beginSave(id))
        assertEquals(StudioPhase.CANCELLING, (sessions.state.value as StudioState.Active).phase)
        sessions.finish(id, StudioState.Failed(StudioError.FAILED))
        assertEquals(StudioState.Cancelled, sessions.state.value)
    }

    @Test fun duplicateSubmitAndLateCancellationCannotTouchNextRequest() {
        val id = start()
        assertNotNull(sessions.claim(id))
        assertNull(sessions.claim(id))
        sessions.start(model, request, 8000, false) { fail("duplicate submit") }
        sessions.finish(id, StudioState.Cancelled)
        val next = start()
        assertNotEquals(id, next)
        sessions.cancel(id)
        sessions.finish(id, StudioState.Failed(StudioError.FAILED))
        assertNotNull(sessions.claim(next))
        assertTrue(sessions.beginSave(next))
        sessions.cancel(next)
        assertEquals(StudioPhase.SAVING, (sessions.state.value as StudioState.Active).phase)
    }

    @Test fun activeFailureKeepsItsAttemptWhileRejectedRequestsDoNot() {
        val id = start()
        assertNotNull(sessions.claim(id))
        sessions.progress(id, 0)
        sessions.finish(id, StudioState.Failed(StudioError.FAILED))
        assertEquals(StudioState.Failed(StudioError.FAILED, StudioFailureContext(model.id, StudioPhase.GENERATING)),
            sessions.state.value)
        sessions.start(model, request, 3000, false) { fail("preflight rejection") }
        assertEquals(StudioState.Failed(StudioError.LOW_RAM), sessions.state.value)
    }

    @Test fun cancelledBeforeServiceClaimNeverRuns() {
        val id = start()
        sessions.cancel(id)
        assertNull(sessions.claim(id))
        assertEquals(StudioState.Cancelled, sessions.state.value)
    }

    @Test fun startupFailureUnblocksRetry() {
        sessions.start(model, request, 8000, false) { throw SecurityException() }
        assertEquals(StudioState.Failed(StudioError.START), sessions.state.value)
        assertNotNull(sessions.claim(start()))
    }

    @Test fun neverSilentlyChangesUnsupportedParameters() {
        listOf(
            request.copy(steps = 20), request.copy(prompt = " "), request.copy(width = 768),
            request.copy(negativePrompt = "ignored"), request.copy(seed = -1),
            request.copy(seed = Int.MAX_VALUE.toLong() + 1)
        ).forEach { bad ->
            sessions.start(model, bad, 8000, false) { fail("must not start") }
            assertEquals(StudioState.Failed(StudioError.INVALID), sessions.state.value)
        }
    }

    @Test fun explicitRequestsBlockedBeforeDispatch() {
        listOf("Photorealistic NUDE portrait", "n.u.d.e photo", "Ｅｘｐｌｉｃｉｔ sexual content",
            "色情", "photo nue", "pornografía", "порнография", "निर्वस्त्र", "நிர்வாணம்", "Nacktfoto"
        ).forEach { prompt ->
            sessions.start(model, request.copy(prompt = prompt), 8000, false) { fail("unsupported request") }
            assertTrue(sessions.state.value is StudioState.Failed)
        }
    }

    @Test fun ordinaryScenesAndEverydayTermsRemainUsable() {
        listOf("Children on a bicycle by a lake", "a moth in Sussex", "a new galaxy").forEach { prompt ->
            var ticket: String? = null
            sessions.start(model, request.copy(prompt = prompt), 8000, true) { ticket = it }
            assertTrue(sessions.claim(requireNotNull(ticket))!!.benchmark)
            sessions.finish(requireNotNull(ticket), StudioState.Cancelled)
        }
    }

    @Test fun severalPicturesRunOneAfterAnotherAndKeepWhatIsAlreadySaved() {
        var ticket: String? = null
        sessions.start(model, request, 8000, false, count = 3) { ticket = it }
        val id = requireNotNull(ticket)
        assertEquals(3, sessions.claim(id)?.count)
        assertEquals(1 to 3, (sessions.state.value as StudioState.Active).run { image to images })
        sessions.progress(id, 1)
        assertTrue(sessions.beginSave(id))
        assertTrue(sessions.nextImage(id))
        val second = sessions.state.value as StudioState.Active
        assertEquals(listOf(2, 0), listOf(second.image, second.step))
        assertEquals(StudioPhase.LOADING, second.phase)
        // Stopping during the second picture still shows the first.
        sessions.cancel(id)
        assertFalse(sessions.nextImage(id))
        val done = StudioState.Done("a", 10, null, null, listOf("a"))
        sessions.finish(id, done)
        assertEquals(done, sessions.state.value)
    }

    @Test fun progressShowsTheStepsThatReallyRun() {
        val id = start()
        sessions.claim(id)
        sessions.progress(id, 2, 12)
        assertEquals(12, (sessions.state.value as StudioState.Active).totalSteps)
    }

    @Test fun refuseNativeLoadOnLowAvailableMemoryEvenOnLargePhones() {
        val mib = 1024L * 1024
        assertFalse(studioHeadroom(8_000L * mib, 400L * mib, true, 680L * mib))
        assertFalse(studioHeadroom(1_024L * mib, 400L * mib, false, 680L * mib))
        assertFalse(studioHeadroom(2_048L * mib, 1_400L * mib, false, 680L * mib))
        assertTrue(studioHeadroom(2_048L * mib, 400L * mib, false, 680L * mib))
    }

    private fun start(): String {
        var ticket: String? = null
        sessions.start(model, request, 8000, false) { ticket = it }
        return requireNotNull(ticket)
    }
}
