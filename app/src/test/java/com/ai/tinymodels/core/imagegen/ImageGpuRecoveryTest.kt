package com.ai.tinymodels.core.imagegen

import com.ai.tinymodels.feature.imagegen.ImageModelFitPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ImageGpuRecoveryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun gpuFailureQuarantinesAllLaterPicturesAndJobsInTheProcess() {
        val marker = File(temp.root, "gpu")
        val recovery = ImageGpuRecovery(marker)
        assertTrue(recovery.begin())
        assertTrue(marker.isFile)
        recovery.finish(quarantine = true)
        assertFalse(marker.exists())
        assertTrue(recovery.isQuarantined())
        repeat(4) { assertFalse(recovery.begin()) }
        // Recoverable failures can be tried again only in a new process.
        assertTrue(ImageGpuRecovery(marker).begin())
    }

    /** Swiping the app away or an update ends the process during GPU work too, so once proves nothing. */
    @Test fun oneAppThatEndedDuringGpuWorkIsNotACrash() {
        val marker = File(temp.root, "gpu")
        assertTrue(ImageGpuRecovery(marker).begin())
        val next = ImageGpuRecovery(marker)
        assertFalse(next.hasAbandonedAttempt())
        assertFalse(next.isQuarantined())
        assertNull(next.notice.value)
        assertTrue(next.begin())
        next.finish(quarantine = false)
        // A picture that worked starts the count again.
        assertTrue(ImageGpuRecovery(marker).begin())
        assertFalse(ImageGpuRecovery(marker).hasAbandonedAttempt())
    }

    @Test fun startingTheAppAgainWithoutTheGpuDoesNotCount() {
        val marker = File(temp.root, "gpu")
        assertTrue(ImageGpuRecovery(marker).begin())
        repeat(5) { assertFalse(ImageGpuRecovery(marker).hasAbandonedAttempt()) }
    }

    @Test fun twoInARowRequireDurableCpuSelectionBeforeRemoval() = runTest {
        val marker = File(temp.root, "gpu")
        repeat(2) { assertTrue(ImageGpuRecovery(marker).begin()) }
        val afterCrash = ImageGpuRecovery(marker)
        assertTrue(afterCrash.hasAbandonedAttempt())
        assertEquals(ImageGpuNotice.CRASHED, afterCrash.notice.value)
        assertFalse(afterCrash.begin())
        assertTrue(runCatching { afterCrash.recoverAfterCrash { error("Disk unavailable") } }.isFailure)
        assertTrue(marker.exists())
        var persistedCpu = false
        afterCrash.recoverAfterCrash { persistedCpu = true }
        assertTrue(persistedCpu)
        assertFalse(marker.exists())
        assertFalse(afterCrash.hasAbandonedAttempt())
        assertFalse(afterCrash.begin()) // requires a fresh process and explicit Auto
        assertEquals("still told why", ImageGpuNotice.CRASHED, afterCrash.notice.value)
        assertTrue(ImageGpuRecovery(marker).begin())
    }

    @Test fun aGpuFailureSaysSo() {
        val recovery = ImageGpuRecovery(File(temp.root, "gpu"))
        assertNull(recovery.notice.value)
        assertTrue(recovery.begin())
        recovery.finish(quarantine = true)
        assertEquals(ImageGpuNotice.FAILED, recovery.notice.value)
    }

    @Test fun successClearsMarkerAndAllowsAnotherImage() {
        val marker = File(temp.root, "gpu")
        val recovery = ImageGpuRecovery(marker)
        repeat(2) {
            assertTrue(recovery.begin())
            recovery.finish(quarantine = false)
            assertFalse(marker.exists())
        }
    }

    @Test fun markerWriteFailureIsFailClosed() {
        val invalidParent = temp.newFile()
        val recovery = ImageGpuRecovery(File(invalidParent, "gpu"))
        assertFalse(recovery.begin())
        assertTrue(recovery.isQuarantined())
    }

    @Test fun gpuTimeoutLeavesACpuAttemptWithItsEntireOwnDeadline() = runTest {
        val cpuLimit = 600_000L
        val gpuLimit = ImageAccelerationPolicy.gpuDeadlineMs(cpuLimit)
        assertTrue(gpuLimit < cpuLimit)
        assertNull(withTimeoutOrNull(gpuLimit) { delay(gpuLimit + 1); "gpu" })
        // This would be impossible with the old shared 600-second deadline.
        assertEquals("cpu", withTimeout(cpuLimit) { delay(cpuLimit - 1); "cpu" })
    }

    @Test fun gpuNeedsExtraSharedRamAndHonorsSystemLowMemory() {
        val mib = 1024L * 1024
        val weights = 683 * mib
        val system = 400 * mib
        val cpuFree = 2_000 * mib
        assertTrue(ImageModelFitPolicy.hasHeadroom(cpuFree, system, false, weights))
        assertFalse(ImageModelFitPolicy.hasGpuHeadroom(cpuFree, system, false, weights))
        assertTrue(ImageModelFitPolicy.hasGpuHeadroom(4_000 * mib, system, false, weights))
        assertFalse(ImageModelFitPolicy.hasGpuHeadroom(8_000 * mib, system, true, weights))
    }
}
