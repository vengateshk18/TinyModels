package com.ai.tinymodels.feature.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerMotionReferenceTest {
    private val running = ServerState.Running("http://127.0.0.1:4040/v1", "", "unused", ServerAccess.PHONE)

    @Test fun readyAndStartingScreensBothHaveAStatusHero() {
        val ready = serverMotionPresentation(ServerState.Idle, ServerDetailModelPhase.SETUP, false, false)
        val loading = serverMotionPresentation(ServerState.Starting, ServerDetailModelPhase.STARTING, false, false)
        val connecting = serverMotionPresentation(ServerState.Connecting, ServerDetailModelPhase.CONNECTING, false, false)
        assertEquals(ServerHeroPhase.READY, ready.hero)
        assertTrue(ready.model && ready.access)
        assertEquals(ServerHeroPhase.LOADING, loading.hero)
        assertEquals(ServerHeroPhase.CONNECTING, connecting.hero)
        assertEquals(ServerProgress.STATUS, loading.progress)
        assertEquals(ServerFooterAction.STOP, loading.action)
        assertFalse(connecting.access)
    }

    @Test fun emptyCatalogUsesPinnedBrowseButUnresolvedCatalogNeverOffersStart() {
        val empty = serverMotionPresentation(ServerState.Idle, ServerDetailModelPhase.EMPTY, false, false)
        val loading = serverMotionPresentation(ServerState.Idle, ServerDetailModelPhase.CATALOG, false, false)
        assertEquals(ServerFooterAction.BROWSE, empty.action)
        assertFalse(empty.model || empty.access)
        assertEquals(ServerFooterAction.NONE, loading.action)
        assertEquals(ServerProgress.STATUS, loading.progress)
    }

    @Test fun liveSwitchOnlyMovesModelMeterAndKeepsConnectionAndStopInPlace() {
        val ready = serverMotionPresentation(running, ServerDetailModelPhase.READY, true, false)
        val switching = serverMotionPresentation(running, ServerDetailModelPhase.SWITCHING, true, false)
        val failed = serverMotionPresentation(running, ServerDetailModelPhase.LOAD_FAILED, true, false)
        assertEquals(ServerProgress.MODEL, switching.progress)
        assertEquals(ready, switching.copy(progress = ServerProgress.NONE))
        assertEquals(ready, failed)
        assertEquals(ServerHeroPhase.LIVE, switching.hero)
        assertTrue(switching.connection)
        assertEquals(ServerFooterAction.STOP, switching.action)
    }

    @Test fun startFailureOffersRetryWhileShutdownKeepsOnlyItsDisabledAction() {
        val noWifi = ServerState.Failed(ServerFailure.NO_WIFI)
        val error = serverMotionPresentation(noWifi, ServerDetailModelPhase.SETUP, false, false)
        val denied = serverMotionPresentation(ServerState.Idle, ServerDetailModelPhase.SETUP, false, true)
        val stopping = serverMotionPresentation(ServerState.Stopping, ServerDetailModelPhase.STOPPING, true, false)
        val stopped = serverMotionPresentation(ServerState.Idle, ServerDetailModelPhase.SETUP, true, false)
        assertEquals(ServerHeroPhase.START_ERROR, error.hero)
        assertEquals(error, denied)
        assertEquals(ServerFooterAction.RETRY, error.action)
        assertEquals(ServerProgress.STATUS, stopping.progress)
        assertFalse(stopping.model || stopping.access || stopping.connection)
        assertEquals(ServerFooterAction.STOPPING, stopping.action)
        assertEquals(ServerHeroPhase.STOPPED, stopped.hero)
    }

    @Test fun landscapeUsesTwoPanesOnlyWhenReadableAtTheCurrentFontScale() {
        assertFalse(useWideServerDetail(390f, 1f))
        assertTrue(useWideServerDetail(600f, 1f))
        assertTrue(useWideServerDetail(860f, 1.3f))
        assertFalse(useWideServerDetail(860f, 1.6f))
    }
}
