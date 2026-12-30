package com.ai.tinymodels.feature.server

import com.ai.tinymodels.core.ui.tiny.TinyMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerSceneTest {
    private fun scene(state: ServerState, model: ServerDetailModelPhase, live: Boolean = false, denied: Boolean = false, wifiLost: Boolean = false, timeUp: Boolean = false) =
        serverScene(serverMotionPresentation(state, model, live, denied).hero, model, wifiLost, timeUp)
    private val running = ServerState.Running("http://127.0.0.1:1/v1", "", "k", ServerAccess.WIFI)

    @Test fun `every event of the server has its own picture`() {
        val shown = listOf(
            scene(ServerState.Idle, ServerDetailModelPhase.CATALOG), scene(ServerState.Idle, ServerDetailModelPhase.EMPTY),
            scene(ServerState.Idle, ServerDetailModelPhase.SETUP), scene(ServerState.Starting, ServerDetailModelPhase.STARTING),
            scene(ServerState.Connecting, ServerDetailModelPhase.CONNECTING), scene(running, ServerDetailModelPhase.READY),
            scene(running, ServerDetailModelPhase.SWITCHING), scene(running, ServerDetailModelPhase.LOAD_FAILED),
            scene(running, ServerDetailModelPhase.READY, wifiLost = true), scene(ServerState.Failed(ServerFailure.NO_WIFI), ServerDetailModelPhase.SETUP),
            scene(ServerState.Stopping, ServerDetailModelPhase.STOPPING), scene(ServerState.Idle, ServerDetailModelPhase.SETUP, live = true),
            scene(ServerState.Idle, ServerDetailModelPhase.SETUP, live = true, timeUp = true)
        )
        assertEquals(ServerScene.entries.toSet(), shown.toSet())
        assertEquals(ServerScene.entries.size, shown.size)
    }

    @Test fun `losing the Wi-Fi comes before trouble with the model`() =
        assertEquals(ServerScene.WIFI_LOST, scene(running, ServerDetailModelPhase.LOAD_FAILED, wifiLost = true))

    @Test fun `an old time-up is forgotten once something goes wrong`() =
        assertEquals(ServerScene.FAILED, scene(ServerState.Failed(ServerFailure.TOO_HOT), ServerDetailModelPhase.SETUP, timeUp = true))

    @Test fun `Tiny reacts to whoever is being served`() {
        val moods = ServerTurnSource.entries.filter { it != ServerTurnSource.SWITCH }.map { ServerScene.LIVE.mood(it) }
        assertEquals(moods.size, moods.toSet().size)
        assertNotEquals("calm while nobody asks", TinyMood.HAPPY, ServerScene.LIVE.mood(null))
        assertTrue(TinyMood.WORRIED == ServerScene.FAILED.mood(null))
    }
}
