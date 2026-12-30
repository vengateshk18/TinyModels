package com.ai.tinymodels.data.addons

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PictureCheckDownloadTest {
    private var here = false
    private var partial = 0L
    private var next: suspend ((Long) -> Unit) -> Unit = {}

    private fun TestScope.check() = PictureCheckDownload(
        backgroundScope, StandardTestDispatcher(testScheduler), total = 100,
        verified = { here }, partial = { partial }, freeBytes = { 1_000 }, download = { next(it) }, remove = { here = false; partial = 0 }
    ).also { it.refresh(); runCurrent() }

    @Test fun goesFromMissingToReady() = runTest {
        val check = check()
        assertEquals(AddOnState.Missing, check.state.value)
        val finish = CompletableDeferred<Unit>()
        next = { it(40); finish.await(); here = true }
        check.start(); runCurrent()
        assertEquals(AddOnState.Downloading(.4f, 40, 100), check.state.value)
        finish.complete(Unit); runCurrent()
        assertEquals(AddOnState.Ready, check.state.value)
    }

    @Test fun pauseKeepsWhatArrivedAndDiscardDropsIt() = runTest {
        val check = check()
        next = { it(40); partial = 40; CompletableDeferred<Unit>().await() }
        check.start(); runCurrent()
        check.pause(); runCurrent()
        assertEquals(AddOnState.Paused(40, 100), check.state.value)
        check.remove(); runCurrent()
        assertEquals(AddOnState.Missing, check.state.value)
    }

    @Test fun aFailureSaysWhetherSpaceIsTheReason() = runTest {
        val check = check()
        next = { throw IOException("offline") }
        check.start(); runCurrent()
        assertEquals(AddOnState.Failed(noSpace = false), check.state.value)
        next = { here = true }
        check.start(); runCurrent()
        assertEquals("trying again works", AddOnState.Ready, check.state.value)
    }

    @Test fun nothingIsDownloadedWithoutRoomForIt() = runTest {
        val check = PictureCheckDownload(
            backgroundScope, StandardTestDispatcher(testScheduler), total = 100, verified = { false }, partial = { 0 },
            freeBytes = { 50 }, download = { error("must not start") }, remove = {}
        )
        check.start(); runCurrent()
        assertEquals(AddOnState.Failed(noSpace = true), check.state.value)
    }
}
